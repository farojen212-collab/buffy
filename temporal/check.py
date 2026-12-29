"""Isolated retry test. Uses stand-in activities and calls no real service."""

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
from datetime import timedelta

import workflows
from temporalio import activity
from temporalio.testing import WorkflowEnvironment
from temporalio.worker import Worker

TASK_QUEUE = "buffy-webhooks-check"
attempts = {"ensure_application": 0, "send_event": 0}


@activity.defn(name="ensure_application")
async def standin_ensure_application(request: dict) -> dict:
    attempts["ensure_application"] += 1
    return {"application_id": "app_standin_" + request["app_uid"], "created": False}


@activity.defn(name="send_event")
async def standin_send_event(request: dict) -> dict:
    attempts["send_event"] += 1
    if attempts["send_event"] == 1:
        raise RuntimeError("stand-in transient failure")
    return {"message_id": "msg_standin_1", "event_type": request["event_type"]}


async def main():
    request = {
        "app_uid": "buffy-demo",
        "name": "Buffy buffy-demo",
        "event_type": "chat.message.created",
        "payload": {"text": "hello"},
        "event_id": "evt_check_1",
    }
    async with await WorkflowEnvironment.start_local(
        dev_server_download_version="v1.10.1",
        dev_server_startup_timeout=timedelta(minutes=1),
    ) as env:
        async with Worker(
            env.client,
            task_queue=TASK_QUEUE,
            workflows=[workflows.WebhookDeliveryWorkflow],
            activities=[standin_ensure_application, standin_send_event],
            activity_executor=ThreadPoolExecutor(),
        ):
            result = await env.client.execute_workflow(
                workflows.WebhookDeliveryWorkflow.run,
                request,
                id="check-" + request["event_id"],
                task_queue=TASK_QUEUE,
            )
    assert result == {
        "application": {"application_id": "app_standin_buffy-demo", "created": False},
        "message": {"message_id": "msg_standin_1", "event_type": "chat.message.created"},
    }, result
    assert attempts["ensure_application"] == 1, attempts
    assert attempts["send_event"] == 2, attempts
    print("Workflow status: completed")
    print("ensure_application attempts: %d" % attempts["ensure_application"])
    print("send_event attempts: %d" % attempts["send_event"])


if __name__ == "__main__":
    asyncio.run(main())
