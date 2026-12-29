"""Temporal activities that wrap the real Svix webhook calls."""

import sys
from pathlib import Path

from temporalio import activity

WEBHOOKS_DIR = Path(__file__).resolve().parent.parent / "webhooks"


def _load_svix_module():
    path = str(WEBHOOKS_DIR)
    if path not in sys.path:
        sys.path.insert(0, path)
    import svix_webhooks

    return svix_webhooks


@activity.defn(name="ensure_application")
async def ensure_application(request: dict) -> dict:
    svix_webhooks = _load_svix_module()
    webhooks = svix_webhooks.SvixWebhooks()
    application = webhooks.ensure_application(request["app_uid"], request.get("name"))
    return {"application_id": application.id}


@activity.defn(name="send_event")
async def send_event(request: dict) -> dict:
    svix_webhooks = _load_svix_module()
    webhooks = svix_webhooks.SvixWebhooks()
    message = webhooks.send_event(
        request["app_uid"],
        request["event_type"],
        request.get("payload") or {},
        request.get("event_id"),
    )
    return {"message_id": message.id, "event_type": message.event_type}
