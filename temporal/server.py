"""Local Temporal development server with Web UI. Development only."""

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
from datetime import timedelta

from temporalio.testing import WorkflowEnvironment


async def main():
    env = await WorkflowEnvironment.start_local(
        dev_server_download_version="v1.10.1",
        dev_server_startup_timeout=timedelta(minutes=1),
        port=7233,
        ui=True,
        ui_port=8233,
    )
    try:
        print("Temporal Web UI: http://localhost:8233", flush=True)
        await asyncio.Event().wait()
    finally:
        await env.shutdown()


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
