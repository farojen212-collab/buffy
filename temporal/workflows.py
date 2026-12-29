"""Durable Temporal workflow for Svix webhook delivery."""

from datetime import timedelta

from temporalio import workflow
from temporalio.common import RetryPolicy

with workflow.unsafe.imports_passed_through():
    import activities


@workflow.defn
class WebhookDeliveryWorkflow:
    @workflow.run
    async def run(self, request: dict) -> dict:
        app_uid = request["app_uid"]
        application = await workflow.execute_activity(
            activities.ensure_application,
            {"app_uid": app_uid, "name": request.get("name") or "Buffy " + app_uid},
            start_to_close_timeout=timedelta(seconds=30),
            retry_policy=RetryPolicy(maximum_attempts=5),
        )
        message = await workflow.execute_activity(
            activities.send_event,
            {
                "app_uid": app_uid,
                "event_type": request["event_type"],
                "payload": request.get("payload") or {},
                "event_id": request.get("event_id") or "evt_" + workflow.uuid4().hex,
            },
            start_to_close_timeout=timedelta(seconds=60),
            retry_policy=RetryPolicy(maximum_attempts=5),
        )
        return {"application": application, "message": message}
