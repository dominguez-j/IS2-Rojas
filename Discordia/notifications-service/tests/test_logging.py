import json
import logging

from app.core.logging import configure_logging, get_logger


def test_ecs_keeps_original_level_and_cloud_logging_severity(caplog) -> None:
    configure_logging("TRACE", environment="test", version="test-revision")
    try:
        logger = get_logger("app.test_workflow")
        logger.trace("workflow.started", request_id="diagnostic")
        logger.debug("workflow.duplicate", outcome="ignored")
        logger.info("workflow.completed", outcome="success")
        logger.warning(
            "workflow.retry", outcome="retry", reason="TEMPORARY_FAILURE", error_type="TimeoutError"
        )
        logger.error("workflow.failed", outcome="technical_failure")

        entries = [json.loads(record.getMessage()) for record in caplog.records]
        assert [entry["log"]["level"] for entry in entries] == [
            "TRACE",
            "DEBUG",
            "INFO",
            "WARN",
            "ERROR",
        ]
        assert [entry["severity"] for entry in entries] == [
            "DEBUG",
            "DEBUG",
            "INFO",
            "WARNING",
            "ERROR",
        ]
        assert entries[0]["request_id"] == "diagnostic"
        assert entries[3]["event"] == {
            "action": "workflow.retry",
            "outcome": "retry",
            "reason": "TEMPORARY_FAILURE",
        }
        assert entries[3]["error"] == {"type": "TimeoutError"}
        assert entries[3]["service"] == {
            "name": "notifications-service",
            "environment": "test",
            "version": "test-revision",
        }
        assert "@timestamp" in entries[3]
    finally:
        configure_logging("INFO")
        logging.getLogger("app").setLevel(logging.INFO)
