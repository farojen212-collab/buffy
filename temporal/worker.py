"""Run the Temporal worker for the webhook delivery workflow."""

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

import asyncio
from concurrent.futures import ThreadPoolExecutor

import activities
import workflows
from temporalio.client import Client
from temporalio.envconfig import ClientConfig
from temporalio.worker import Worker

TASK_QUEUE = "buffy-webhooks"


async def main():
    config = ClientConfig.load_client_connect_config()
    config.setdefault("target_host", "localhost:7233")
    client = await Client.connect(**config)
    worker = Worker(
        client,
        task_queue=TASK_QUEUE,
        workflows=[workflows.WebhookDeliveryWorkflow],
        activities=[activities.ensure_application, activities.send_event],
        activity_executor=ThreadPoolExecutor(),
    )
    await worker.run()


if __name__ == "__main__":
    asyncio.run(main())
