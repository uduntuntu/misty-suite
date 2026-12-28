# Misty API Debug Proxy 0.2.0

The browser-based request editor has been replaced by a read-only monitor. API clients now send requests directly through the proxy.

Request and response bodies are relayed without reformatting. Upstream responses are requested without compression and JSON is formatted for readability in the monitor.

Upstream authentication remains configurable at startup. Client authentication is not included in this release.
