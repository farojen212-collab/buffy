"""Start one webhook delivery workflow. This runs the real Svix calls."""

import sys
from pathlib import Path

try:
    import temporalio  # noqa: F401
except ImportError:
    _venv = Path(__file__).resolve().parent.parent / "webhooks" / ".venv"
    _python = _venv / ("Scripts/python.exe" if sys.platform == "win32" else "bin/python")
    if sys.prefix != str(_venv.resolve()) and _python.exists():
        import subprocess

        sys.exit(subprocess.call([str(_python), *sys.argv]))
    raise

import argparse
import asyncio
import json
import uuid

import workflows
from temporalio.client import Client
from temporalio.envconfig import ClientConfig

TASK_QUEUE = "buffy-webhooks"


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description="Send a Buffy event through Svix as a Temporal workflow.")
    parser.add_argument("--app-uid", default="buffy-demo", help="Customer application ID.")
    parser.add_argument("--event", default="chat.message.created", help="Event type.")
    parser.add_argument("--payload", default="{}", help="Extra JSON payload fields.")
    parser.add_argument("--event-id", default=None, help="Fixed event ID (idempotency key) for retries.")
    return parser.parse_args(argv)


async def main():
    args = parse_args()
    config = ClientConfig.load_client_connect_config()
    config.setdefault("target_host", "localhost:7233")
    client = await Client.connect(**config)
    event_id = args.event_id or "evt_" + uuid.uuid4().hex
    request = {
        "app_uid": args.app_uid,
        "event_type": args.event,
        "payload": json.loads(args.payload),
        "event_id": event_id,
    }
    result = await client.execute_workflow(
        workflows.WebhookDeliveryWorkflow.run,
        request,
        id="webhook-" + event_id,
        task_queue=TASK_QUEUE,
    )
    print(json.dumps(result))


if __name__ == "__main__":
    asyncio.run(main())
