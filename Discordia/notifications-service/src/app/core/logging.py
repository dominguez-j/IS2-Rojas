"""Application logs in ECS-shaped JSON for Cloud Logging."""

import logging
import sys
from typing import Any, cast

import structlog

_TRACE = 5


class WorkflowLogger(structlog.stdlib.BoundLogger):
    def trace(self, event: str, **fields: Any) -> None:
        if self._logger.isEnabledFor(_TRACE):
            args, kwargs = self._process_event("trace", event, fields)
            self._logger.log(_TRACE, *args, **kwargs)


def configure_logging(
    log_level: str,
    *,
    service_name: str = "notifications-service",
    environment: str = "local",
    version: str = "unknown",
) -> None:
    """Keep diagnostics on the application logger, independently of SDK verbosity."""
    logging.addLevelName(_TRACE, "TRACE")
    logging.basicConfig(format="%(message)s", level=logging.INFO, stream=sys.stdout)
    logging.getLogger("app").setLevel(log_level.upper())

    def ecs(_logger: Any, _method: str, fields: dict[str, Any]) -> dict[str, Any]:
        level = fields.pop("level").upper()
        action = fields.pop("event")
        event = {"action": action}
        for key in ("outcome", "reason"):
            if (value := fields.pop(key, None)) is not None:
                event[key] = value
        if (error_type := fields.pop("error_type", None)) is not None:
            fields["error"] = {"type": error_type}
        if (http_method := fields.pop("http_method", None)) is not None:
            fields["http"] = {"request": {"method": http_method}}
            if (status := fields.pop("status_code", None)) is not None:
                fields["http"]["response"] = {"status_code": status}
        fields.update(
            event=event,
            message=fields.get("message", action),
            severity={"WARN": "WARNING", "WARNING": "WARNING", "TRACE": "DEBUG"}.get(level, level),
            log={"level": "WARN" if level == "WARNING" else level, "logger": fields.pop("logger")},
            service={"name": service_name, "environment": environment, "version": version},
        )
        return fields

    structlog.configure(
        processors=[
            structlog.contextvars.merge_contextvars,
            structlog.stdlib.add_logger_name,
            structlog.processors.add_log_level,
            structlog.processors.TimeStamper(fmt="iso", utc=True, key="@timestamp"),
            ecs,
            structlog.processors.JSONRenderer(),
        ],
        logger_factory=structlog.stdlib.LoggerFactory(),
        wrapper_class=WorkflowLogger,
        cache_logger_on_first_use=True,
    )


def get_logger(name: str) -> WorkflowLogger:
    return cast(WorkflowLogger, structlog.get_logger(name))
