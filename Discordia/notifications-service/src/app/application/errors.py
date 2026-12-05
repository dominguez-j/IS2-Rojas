class PermanentDeliveryError(Exception):
    """The provider rejected a delivery that should not be retried."""


class LostDeliveryClaimError(Exception):
    """The current attempt no longer owns its inbox row."""
