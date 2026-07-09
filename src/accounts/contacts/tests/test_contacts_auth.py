# Copyright 2026 Google LLC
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
Tests for contacts JWT authentication, validation edge cases,
and application startup error handling
"""

import datetime
import json
import unittest
from unittest.mock import patch, mock_open

import jwt
from sqlalchemy.exc import OperationalError

from contacts.contacts import create_app
from contacts.tests.constants import (
    EXAMPLE_CONTACT,
    EXAMPLE_USER,
    EXAMPLE_PRIVATE_KEY,
    EXAMPLE_PUBLIC_KEY,
    EXAMPLE_HEADERS,
)


def create_new_contact(**kwargs):
    """Helper method for creating new contacts from template"""
    example_contact = EXAMPLE_CONTACT.copy()
    example_contact.update(kwargs)
    return example_contact


class TestContactsAuth(unittest.TestCase):
    """Test cases for JWT auth and validation edge cases"""

    def setUp(self):
        """Setup Flask TestClient and mock contacts_db"""
        with patch("contacts.contacts.open", mock_open(read_data="foo")):
            with patch(
                "os.environ",
                {
                    "VERSION": "1",
                    "LOCAL_ROUTING": "123456789",
                    "PUBLIC_KEY": "1",
                    "ENABLE_TRACING": "false",
                },
            ):
                with patch("contacts.contacts.ContactsDb") as mock_db:
                    self.mocked_db = mock_db
                    self.flask_app = create_app()
                    self.flask_app.config["TESTING"] = True
                    self.test_app = self.flask_app.test_client()
                    self.flask_app.config["PUBLIC_KEY"] = EXAMPLE_PUBLIC_KEY
                    self.mocked_db.return_value.get_contacts.return_value = []

    def test_get_contacts_401_missing_auth_header(self):
        """test getting contacts with no Authorization header"""
        response = self.test_app.get("/contacts/{}".format(EXAMPLE_USER))
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data, b"authentication denied")
        self.mocked_db.return_value.get_contacts.assert_not_called()

    def test_create_contact_401_missing_auth_header(self):
        """test adding a contact with no Authorization header"""
        response = self.test_app.post(
            "/contacts/{}".format(EXAMPLE_USER),
            content_type="application/json",
            data=json.dumps(create_new_contact()),
        )
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data, b"authentication denied")
        self.mocked_db.return_value.add_contact.assert_not_called()

    def test_get_contacts_401_wrong_user(self):
        """test that a user cannot read another user's contacts"""
        response = self.test_app.get(
            "/contacts/otheruser", headers=EXAMPLE_HEADERS
        )
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data, b"authentication denied")
        self.mocked_db.return_value.get_contacts.assert_not_called()

    def test_create_contact_401_wrong_user(self):
        """test that a user cannot add contacts for another user"""
        response = self.test_app.post(
            "/contacts/otheruser",
            headers=EXAMPLE_HEADERS,
            data=json.dumps(create_new_contact()),
        )
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data, b"authentication denied")
        self.mocked_db.return_value.add_contact.assert_not_called()

    def test_get_contacts_401_expired_token(self):
        """test getting contacts with an expired JWT"""
        expired_payload = {
            "user": EXAMPLE_USER,
            "acct": "1234512345",
            "exp": datetime.datetime.now(tz=datetime.timezone.utc)
            - datetime.timedelta(hours=1),
        }
        expired_token = jwt.encode(
            expired_payload, EXAMPLE_PRIVATE_KEY, algorithm="RS256"
        )
        headers = {
            "Authorization": "Bearer {}".format(expired_token),
            "content-type": "application/json",
        }
        response = self.test_app.get(
            "/contacts/{}".format(EXAMPLE_USER), headers=headers
        )
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data, b"authentication denied")

    def test_create_contact_401_expired_token(self):
        """test adding a contact with an expired JWT"""
        expired_payload = {
            "user": EXAMPLE_USER,
            "acct": "1234512345",
            "exp": datetime.datetime.now(tz=datetime.timezone.utc)
            - datetime.timedelta(hours=1),
        }
        expired_token = jwt.encode(
            expired_payload, EXAMPLE_PRIVATE_KEY, algorithm="RS256"
        )
        headers = {
            "Authorization": "Bearer {}".format(expired_token),
            "content-type": "application/json",
        }
        response = self.test_app.post(
            "/contacts/{}".format(EXAMPLE_USER),
            headers=headers,
            data=json.dumps(create_new_contact()),
        )
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data, b"authentication denied")
        self.mocked_db.return_value.add_contact.assert_not_called()

    def test_create_contact_400_missing_required_fields(self):
        """test adding a contact with missing required fields"""
        for missing_field in ("label", "account_num", "routing_num", "is_external"):
            incomplete_contact = create_new_contact()
            del incomplete_contact[missing_field]
            response = self.test_app.post(
                "/contacts/{}".format(EXAMPLE_USER),
                headers=EXAMPLE_HEADERS,
                data=json.dumps(incomplete_contact),
            )
            self.assertEqual(response.status_code, 400)
            self.assertEqual(response.data, b"missing required field(s)")
            self.mocked_db.return_value.add_contact.assert_not_called()

    def test_create_contact_400_label_sanitized_with_bleach(self):
        """test that string fields are sanitized before validation"""
        contact = create_new_contact(label="<b>jdoe</b>")
        response = self.test_app.post(
            "/contacts/{}".format(EXAMPLE_USER),
            headers=EXAMPLE_HEADERS,
            data=json.dumps(contact),
        )
        # bleach escapes the markup, so the cleaned label fails validation
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data, b"invalid account label")
        self.mocked_db.return_value.add_contact.assert_not_called()

    def test_create_contact_201_with_non_conflicting_existing_contacts(self):
        """test adding a contact when other distinct contacts already exist"""
        self.mocked_db.return_value.get_contacts.return_value = [
            create_new_contact(
                label="existing", account_num="9999999999", routing_num="999999999"
            )
        ]
        new_contact = create_new_contact()
        response = self.test_app.post(
            "/contacts/{}".format(EXAMPLE_USER),
            headers=EXAMPLE_HEADERS,
            data=json.dumps(new_contact),
        )
        self.assertEqual(response.status_code, 201)
        self.mocked_db.return_value.add_contact.assert_called_once()

    def test_create_contact_201_external_contact_allowed(self):
        """test adding an external contact with a non-local routing number"""
        self.flask_app.config["LOCAL_ROUTING"] = "123456789"
        external_contact = create_new_contact(
            routing_num="987654321", is_external=True
        )
        response = self.test_app.post(
            "/contacts/{}".format(EXAMPLE_USER),
            headers=EXAMPLE_HEADERS,
            data=json.dumps(external_contact),
        )
        self.assertEqual(response.status_code, 201)
        contact_object = self.mocked_db.return_value.add_contact.call_args[0][0]
        self.assertTrue(contact_object["is_external"])


class TestCreateAppStartup(unittest.TestCase):
    """Test cases for application startup paths"""

    def test_create_app_exits_on_db_connection_failure(self):
        """test that the app exits when the database connection fails"""
        with patch("contacts.contacts.open", mock_open(read_data="foo")):
            with patch(
                "os.environ",
                {
                    "VERSION": "1",
                    "LOCAL_ROUTING": "123456789",
                    "PUBLIC_KEY": "1",
                    "ENABLE_TRACING": "false",
                },
            ):
                with patch(
                    "contacts.contacts.ContactsDb",
                    side_effect=OperationalError(None, None, None),
                ):
                    with self.assertRaises(SystemExit) as ctx:
                        create_app()
                    self.assertEqual(ctx.exception.code, 1)

    def test_create_app_with_tracing_enabled(self):
        """test that tracing setup runs when ENABLE_TRACING is true"""
        with patch("contacts.contacts.open", mock_open(read_data="foo")):
            with patch(
                "os.environ",
                {
                    "VERSION": "1",
                    "LOCAL_ROUTING": "123456789",
                    "PUBLIC_KEY": "1",
                    "ENABLE_TRACING": "true",
                },
            ):
                with patch("contacts.contacts.ContactsDb"), patch(
                    "contacts.contacts.trace"
                ) as mock_trace, patch(
                    "contacts.contacts.CloudTraceSpanExporter"
                ), patch(
                    "contacts.contacts.set_global_textmap"
                ) as mock_set_textmap, patch(
                    "contacts.contacts.FlaskInstrumentor"
                ) as mock_instrumentor:
                    app = create_app()
                    self.assertIsNotNone(app)
                    mock_trace.set_tracer_provider.assert_called_once()
                    mock_set_textmap.assert_called_once()
                    mock_instrumentor.return_value.instrument_app.assert_called_once_with(app)
