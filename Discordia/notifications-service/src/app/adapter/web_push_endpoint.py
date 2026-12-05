import re
from urllib.parse import urlsplit

_WEB_PUSH_HOSTS = {
    "fcm.googleapis.com",
    "push.services.mozilla.com",
    "updates.push.services.mozilla.com",
    "web.push.apple.com",
}
_WNS_HOST = re.compile(r"wns2-[a-z0-9]{1,58}\.notify\.windows\.com")
_URL_WHITESPACE_OR_CONTROL = re.compile(r"[\x00-\x20\x7f]")


def is_wns_host(host: str) -> bool:
    return _WNS_HOST.fullmatch(host) is not None


def allowed_web_push_host(endpoint: str) -> str | None:
    if _URL_WHITESPACE_OR_CONTROL.search(endpoint):
        return None
    try:
        url = urlsplit(endpoint)
        host = url.hostname
    except ValueError:
        return None

    if url.scheme != "https" or host is None or url.netloc.lower() not in {host, f"{host}:443"}:
        return None
    return host if host in _WEB_PUSH_HOSTS or is_wns_host(host) else None
