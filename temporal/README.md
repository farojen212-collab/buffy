# Temporal durable workflow for Svix webhook delivery

## Process

`webhooks/svix_webhooks.py` sends Buffy key events to customer endpoints
through Svix:

1. `SvixWebhooks.ensure_application(app_uid, name)` returns the Svix
   application for `app_uid`, or creates it if it is missing.
2. `SvixWebhooks.send_event(app_uid, event_type, payload, event_id)` sends
   one signed event to every endpoint of that application.

Both steps make network calls to Svix and can fail with transient errors.
Temporal retries a failed step without running the earlier steps again.

## Activities

Each activity wraps one existing method. The wrapper imports the real class
inside its body, so the retry test needs no Svix dependency and makes no
network calls.

1. `ensure_application` (retryable failures: HTTP 429, HTTP 5xx, network
   timeouts). Input: `{"app_uid": str, "name": str}`. Result:
   `{"application_id": str}`. Safe to retry: Svix uses
   `uid=app_uid`, so the call is idempotent.
2. `send_event` (retryable failures: HTTP 429, HTTP 5xx, network timeouts).
   Input: `{"app_uid": str, "event_type": str, "payload": dict,
   "event_id": str}`. Result: `{"message_id": str, "event_type": str}`.
   Safe to retry: `event_id` is passed to Svix as the idempotency key.

The API key is read from `SVIX_API_KEY` by the real code. It is never part
of an activity input or result.

## What Temporal does

When a step fails, Temporal retries it. When the process crashes, the workflow resumes from the last saved step instead of starting over. Temporal calls this durable execution, and it is open source (MIT).

## Files

- `temporal/activities.py`: activity wrappers around the real Svix methods.
- `temporal/workflows.py`: `WebhookDeliveryWorkflow`, which awaits the two
  activities in order with a retry policy.
- `temporal/worker.py`: connects the worker to the Temporal server.
- `temporal/starter.py`: starts one workflow and prints its result.
- `temporal/server.py`: local development server with Web UI at
  http://localhost:8233 (in-memory history, development only).
- `temporal/check.py`: isolated retry test with stand-in activities. It runs
  on a local Temporal server and calls no real service.

The app code is unchanged. The workflow is not wired into the app yet.

## Commands

Install the app dependencies in `webhooks/` first (`svix` and `temporalio`).

Terminal 1, start the local server (development only):

```
python temporal/server.py
```

Open http://localhost:8233 to see the workflow history.

Terminal 2, start the worker:

```
python temporal/worker.py
```

Terminal 3, start one workflow:

```
python temporal/starter.py --app-uid buffy-demo --event chat.message.created
```

Warning: `starter.py` runs the real activities. It calls Svix and can send
real webhooks to customer endpoints. Pass a fixed `--event-id` if you may
retry the starter, so Svix can dedupe the message.

Retry test (no real service calls):

```
python temporal/check.py
```

Learn more: https://learn.temporal.io/getting_started/python/
