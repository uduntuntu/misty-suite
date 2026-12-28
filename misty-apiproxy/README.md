# Misty API Debug Proxy

An on-demand HTTP proxy for inspecting API requests and responses.

## Run

```sh
cargo run --release
```

Enter the API endpoint, optional authentication header and listen address when prompted.

## Usage

Send a POST request to the proxy using your API client. The proxy forwards the request body to the configured endpoint and returns the upstream response without reformatting its body.

Open the proxy address in a browser to inspect the latest completed exchange. The request and response are also displayed in the terminal.

The proxy uses the upstream credentials configured at startup. Clients connecting to the proxy are not authenticated, so run it only where you control access.
