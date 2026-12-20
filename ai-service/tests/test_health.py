"""Tests for health endpoints, request headers, and error handling."""

from fastapi.testclient import TestClient
from app.main import create_app


client = TestClient(create_app())

EXPECTED_SECURITY_HEADERS = {
    "cache-control": "no-store",
    "content-security-policy": "default-src 'none'; frame-ancestors 'none'",
    "permissions-policy": "camera=(), microphone=(), geolocation=()",
    "referrer-policy": "no-referrer",
    "strict-transport-security": "max-age=31536000; includeSubDomains",
    "x-content-type-options": "nosniff",
    "x-frame-options": "DENY",
}


def assert_security_headers(response):
    for name, value in EXPECTED_SECURITY_HEADERS.items():
        assert response.headers.get(name) == value, name


def test_public_health_endpoint():
    response = client.get("/health")
    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "UP"
    assert body["service"] == "smartbiz-ai-service"
    assert body["version"] == "0.1.0"
    assert "timestamp" in body
    assert "X-Request-Id" in response.headers
    assert_security_headers(response)


def test_internal_health_endpoint():
    response = client.get("/internal/v1/health")
    assert response.status_code == 200
    assert response.json()["status"] == "UP"
    assert_security_headers(response)


def test_security_headers_on_error_responses():
    response = client.get("/non-existent-route")
    assert response.status_code == 404
    assert_security_headers(response)

    response = client.post("/internal/v1/ai/forecast", json={"business_ref": "biz-1", "daily_series": []})
    assert response.status_code in (401, 503)
    assert_security_headers(response)


def test_unknown_route_returns_404():
    response = client.get("/non-existent-route")
    assert response.status_code == 404


def test_unhandled_exception_returns_rfc7807_problem():
    app = create_app()

    @app.get("/_test/boom")
    def boom():
        raise RuntimeError("boom")

    local_client = TestClient(app, raise_server_exceptions=False)
    response = local_client.get("/_test/boom")
    assert response.status_code == 500
    body = response.json()
    assert body["status"] == 500
    assert body["title"] == "Internal Server Error"
    assert body["detail"] == "An unexpected internal error occurred."
    assert body["instance"] == "/_test/boom"
