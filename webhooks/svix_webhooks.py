"""Send Buffy key events to customer endpoints through Svix.

Svix signs every message to the Standard Webhooks spec, retries delivery and
keeps delivery logs for each customer endpoint.

The API key is read from the SVIX_API_KEY environment variable.
Never hardcode the key in this file.
"""

import argparse
import json
import os
import sys
import uuid

from svix.api import ApplicationIn, MessageIn, Svix, SvixOptions
from svix.exceptions import HttpError

# Key events of the Buffy assistant that customers can subscribe to.
EVENT_TYPES = (
    "chat.message.created",
    "media.generated",
    "app.update.published",
)


class SvixWebhooks:
    """Small wrapper around the Svix SDK for outbound webhooks."""

    def __init__(self, api_key=None, server_url=None):
        key = api_key if api_key is not None else os.environ.get("SVIX_API_KEY", "")
        if not key:
            raise RuntimeError("SVIX_API_KEY is not set")
        options = SvixOptions(server_url=server_url) if server_url else SvixOptions()
        self.client = Svix(key, options)

    def ensure_application(self, app_uid, name=None):
        """Return the Svix application for app_uid, creating it if needed."""
        try:
            return self.client.application.get(app_uid)
        except HttpError as error:
            if error.status_code != 404:
                raise
            return self.client.application.create(
                ApplicationIn(name=name or app_uid, uid=app_uid)
            )

    def send_event(self, app_uid, event_type, payload=None, event_id=None):
        """Send one signed event to every endpoint of app_uid through Svix."""
        if event_type not in EVENT_TYPES:
            raise ValueError(
                "Unknown event type %r. Use one of: %s"
                % (event_type, ", ".join(EVENT_TYPES))
            )
        message = MessageIn(
            event_type=event_type,
            event_id=event_id or "evt_" + uuid.uuid4().hex,
            payload={"type": event_type, **(payload or {})},
        )
        return self.client.message.create(app_uid, message)


def main(argv=None):
    parser = argparse.ArgumentParser(description="Send a Buffy event through Svix.")
    parser.add_argument("--app-uid", default="buffy-demo", help="Customer application ID.")
    parser.add_argument("--event", default=EVENT_TYPES[0], choices=EVENT_TYPES)
    parser.add_argument("--payload", default="{}", help="Extra JSON payload fields.")
    args = parser.parse_args(argv)

    webhooks = SvixWebhooks()
    webhooks.ensure_application(args.app_uid, name="Buffy " + args.app_uid)
    payload = json.loads(args.payload)
    result = webhooks.send_event(args.app_uid, args.event, payload)
    print("Svix accepted message %s for event %s" % (result.id, result.event_type))
    return 0


if __name__ == "__main__":
    sys.exit(main())