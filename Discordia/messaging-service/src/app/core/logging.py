"""Structured logging configuration shared by all adapters."""

import logging
import sys

import structlog


def configure_logging(log_level: str) -> None:
    """Configure standard-library and structlog output for Cloud Logging."""
    logging.basicConfig(format="%(message)s", level=log_level.upper(), stream=sys.stdout)
    structlog.configure(
        processors=[
            structlog.contextvars.merge_contextvars,
            structlog.processors.add_log_level,
            structlog.processors.TimeStamper(fmt="iso", utc=True),
            structlog.processors.JSONRenderer(),
        ],
        logger_factory=structlog.stdlib.LoggerFactory(),
        wrapper_class=structlog.stdlib.BoundLogger,
        cache_logger_on_first_use=True,
    )


def get_logger() -> structlog.stdlib.BoundLogger:
    """Return the application logger after configuration."""
    return structlog.get_logger()
