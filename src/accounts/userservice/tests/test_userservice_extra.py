# Copyright 2019 Google LLC
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.


"""
Additional tests for userservice covering error/exception branches
and application startup paths.
"""

import unittest
from unittest.mock import patch, mock_open

import bcrypt
import jwt
from sqlalchemy.exc import OperationalError, SQLAlchemyError

from userservice.userservice import create_app
from userservice.tests.constants import (
    EXAMPLE_USER_REQUEST,
    EXAMPLE_USER,
    EXAMPLE_PRIVATE_KEY,
    EXAMPLE_PUBLIC_KEY,
    generate_rsa_key,
)

# A second, non-matching RSA public key, used to prove signature verification
# rejects tokens that were not signed by the corresponding private key.
_WRONG_PUBLIC_KEY = generate_rsa_key()[1]

ENV = {
    'VERSION': '1',
    'TOKEN_EXPIRY_SECONDS': '3600',
    'PRIV_KEY_PATH': '1',
    'PUB_KEY_PATH': '1',
    'ENABLE_TRACING': 'false',
}


def _build_app(env=None, mock_db=None):
    """Build a userservice Flask test client with mocked files/env/db."""
    env = env or ENV
    with patch('userservice.userservice.open', mock_open(read_data='foo')):
        with patch('os.environ', env):
            with patch('userservice.userservice.UserDb') as db_patch:
                if mock_db is not None:
                    db_patch.return_value = mock_db
                app = create_app()
                app.config['TESTING'] = True
                return app, db_patch


class TestUserserviceExtra(unittest.TestCase):
    """Extra tests for compliance-critical error branches."""

    def setUp(self):
        self.flask_app, self.mocked_db = _build_app()
        self.test_app = self.flask_app.test_client()

    def test_login_db_error_returns_500(self):
        """login should return 500 when the database raises SQLAlchemyError."""
        self.mocked_db.return_value.get_user.side_effect = SQLAlchemyError()
        response = self.test_app.get('/login', query_string=EXAMPLE_USER_REQUEST)
        self.assertEqual(response.status_code, 500)
        self.assertEqual(response.data, b'failed to retrieve user information')

    def test_create_user_get_user_db_error_returns_500(self):
        """create_user should return 500 when get_user raises SQLAlchemyError."""
        self.mocked_db.return_value.get_user.side_effect = SQLAlchemyError()
        response = self.test_app.post('/users', data=EXAMPLE_USER_REQUEST.copy())
        self.assertEqual(response.status_code, 500)
        self.assertEqual(response.data, b'failed to create user')

    @patch('bcrypt.checkpw', return_value=True)
    def test_login_jwt_signed_with_rs256_and_contains_expected_claims(self, _mock_checkpw):
        """login token must be RS256-signed and carry the expected JWT claims."""
        self.mocked_db.return_value.get_user.return_value = EXAMPLE_USER.copy()
        self.flask_app.config['PRIVATE_KEY'] = EXAMPLE_PRIVATE_KEY
        response = self.test_app.get('/login', query_string=EXAMPLE_USER_REQUEST)
        self.assertEqual(response.status_code, 200)
        token = response.json['token']
        # header algorithm must be RS256
        self.assertEqual(jwt.get_unverified_header(token)['alg'], 'RS256')
        decoded = jwt.decode(token, key=EXAMPLE_PUBLIC_KEY, algorithms='RS256')
        self.assertEqual(decoded['user'], EXAMPLE_USER['username'])
        self.assertEqual(decoded['acct'], EXAMPLE_USER['accountid'])
        self.assertIn('iat', decoded)
        self.assertIn('exp', decoded)
        # token must not validate against a different (wrong) public key
        with self.assertRaises(jwt.InvalidSignatureError):
            jwt.decode(token, key=_WRONG_PUBLIC_KEY, algorithms='RS256')

    def test_create_user_hashes_password_with_bcrypt(self):
        """create_user must store a bcrypt hash, never the plaintext password."""
        self.mocked_db.return_value.get_user.return_value = None
        self.mocked_db.return_value.generate_accountid.return_value = '123'
        req = EXAMPLE_USER_REQUEST.copy()
        response = self.test_app.post('/users', data=req)
        self.assertEqual(response.status_code, 201)
        stored = self.mocked_db.return_value.add_user.call_args[0][0]
        passhash = stored['passhash']
        # bcrypt hashes start with the $2b$ (or $2a$) identifier
        self.assertTrue(passhash.startswith(b'$2'))
        self.assertNotIn(req['password'].encode(), passhash)
        self.assertTrue(bcrypt.checkpw(req['password'].encode('utf-8'), passhash))


class TestUserserviceStartup(unittest.TestCase):
    """Tests for application startup branches."""

    def test_startup_db_connection_failure_exits(self):
        """create_app should exit if the database connection fails on startup."""
        with patch('userservice.userservice.open', mock_open(read_data='foo')):
            with patch('os.environ', ENV):
                with patch('userservice.userservice.UserDb',
                           side_effect=OperationalError('stmt', {}, Exception())):
                    with self.assertRaises(SystemExit):
                        create_app()

    def test_startup_with_tracing_enabled(self):
        """create_app should wire up tracing when ENABLE_TRACING is true."""
        env = dict(ENV, ENABLE_TRACING='true')
        with patch('userservice.userservice.open', mock_open(read_data='foo')):
            with patch('os.environ', env):
                with patch('userservice.userservice.UserDb'):
                    with patch('userservice.userservice.trace') as mock_trace, \
                         patch('userservice.userservice.TracerProvider'), \
                         patch('userservice.userservice.BatchSpanProcessor'), \
                         patch('userservice.userservice.CloudTraceSpanExporter'), \
                         patch('userservice.userservice.set_global_textmap'), \
                         patch('userservice.userservice.FlaskInstrumentor') as mock_instr:
                        app = create_app()
                        self.assertIsNotNone(app)
                        mock_trace.set_tracer_provider.assert_called_once()
                        mock_instr.return_value.instrument_app.assert_called_once()


if __name__ == '__main__':
    unittest.main()
