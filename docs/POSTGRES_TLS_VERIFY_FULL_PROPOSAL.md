# PostgreSQL TLS `verify-full` Implementation Proposal

Status: **proposal only — not deployed**. Production remains on `DB_SSL_MODE=require`. No application, Docker, Railway, or Supabase configuration was changed for this proposal.

## 1. Current State

- Production database URL uses `sslmode=${DB_SSL_MODE:prefer}` with `DB_SSL_MODE=require`.
- Live connection check showed TLS 1.3 with `TLS_AES_256_GCM_SHA384` (256 bits).
- `require` encrypts the connection but does not validate the server certificate chain or hostname.
- The pooler presents this chain:
  - Leaf: `CN=*.pooler.supabase.com`
  - Intermediate: `CN=Supabase Intermediate 2021 CA`
  - Root: `CN=Supabase Root 2021 CA`
- The system trust store rejects the Supabase private CA. That is expected and is why `require` works without a CA file.

## 2. Correct Supabase CA Certificate

Official certificate source (Supabase documentation):

- `https://supabase-downloads.s3-ap-southeast-1.amazonaws.com/prod/ssl/prod-ca-2021.crt`
- Also linked from Supabase Database Settings as `prod-ca-2021.crt`.

Certificate details from the downloaded file:

| Field | Value |
| --- | --- |
| Subject | `C=US, ST=Delware, L=New Castle, O=Supabase Inc, CN=Supabase Root 2021 CA` |
| Issuer | Same as subject (self-signed root CA) |
| Not before | `2021-04-28 10:56:53 GMT` |
| Not after | `2031-04-26 10:56:53 GMT` |
| SHA-256 fingerprint | `80:70:25:AD:50:D4:ED:21:9D:2C:9C:7D:29:9C:00:4F:82:4E:B0:0C:F7:F6:5A:FE:F6:07:D0:7B:72:E6:CA:FA` |
| File SHA-256 | `700723581420dd1ac98fd7e9ac529f0ef210eadcaf87fc868a3ad7d114c2f3b7` |

## 3. Certificate Validation Already Tested (No Deployment)

The production pooler host is `aws-2-us-east-1.pooler.supabase.com`. The certificate wildcard `*.pooler.supabase.com` matches that host.

Validation performed with the official CA file:

1. OpenSSL against the live pooler with hostname verification:
   - `Verify return code: 0 (ok)`
   - `Verification: OK`
   - Protocol: `TLSv1.3`
   - Cipher: `TLS_AES_256_GCM_SHA384`
2. Live PostgreSQL connection using `sslmode=verify-full` and `sslrootcert=/path/to/prod-ca-2021.crt`:
   - Connected successfully.
   - `pg_stat_ssl`: `ssl=True`, `TLSv1.3`, `TLS_AES_256_GCM_SHA384`, 256 bits.
   - Read-only query on `public.businesses` succeeded.
3. Negative test: `sslmode=verify-full` without the Supabase CA file was rejected with `OperationalError`. Certificate validation fails closed.

## 4. Proposed Code and Image Changes

Do not apply until approved and tested in an isolated environment.

### 4.1 Add the CA certificate to the backend image

Proposed path in the image:

- `/app/certs/prod-ca-2021.crt`

Proposed `docker/backend.Dockerfile` changes in the runtime stage:

```dockerfile
COPY --chown=smartbiz:smartbiz docker/certs/prod-ca-2021.crt /app/certs/prod-ca-2021.crt
```

Place the COPY before `USER smartbiz`, or use the ownership shown above. Verify the file is readable by the runtime user and has no write permission for that user.

The certificate is public trust material, not a secret, but it must be reviewed and pinned to the SHA-256 value above.

### 4.2 Pass `sslrootcert` in the production JDBC URL

Proposed `backend/src/main/resources/application-prod.yml`:

```yaml
spring:
  datasource:
    url: jdbc:postgresql://${DB_HOST:postgres}:${DB_PORT:5432}/${POSTGRES_DB:smartbiz}?sslmode=${DB_SSL_MODE:require}&sslrootcert=${DB_SSL_ROOT_CERT:/app/certs/prod-ca-2021.crt}
```

Keep the existing `DB_SSL_MODE=require` default until rollout. With `sslmode=verify-full`, PostgreSQL JDBC validates both the CA chain and hostname.

### 4.3 Production rollout values

After approval and staging validation:

- `DB_SSL_MODE=verify-full`
- `DB_SSL_ROOT_CERT=/app/certs/prod-ca-2021.crt`

Do not change existing database credentials or other secrets.

## 5. Pre-Deployment Validation Plan

1. Build the backend image and confirm `/app/certs/prod-ca-2021.crt` exists and is readable by the `smartbiz` user.
2. Confirm the certificate SHA-256 fingerprint matches the pinned value above.
3. Start the backend with `DB_SSL_MODE=verify-full` against an isolated database connection or staging instance first.
4. Confirm:
   - `/api/v1/health` is `UP` with `database=UP`.
   - Login and a read-only business request work.
   - Backend logs show no certificate or hostname validation error.
5. Confirm the pooler certificate SAN still matches the configured `DB_HOST`.
6. Test rollback before production (see Section 6).

## 6. Rollback Plan

Rollback must be tested before production rollout.

1. Set `DB_SSL_MODE=require` on the backend service.
2. Redeploy the current known-good commit/deployment, or keep the previous deployment ready:
   - Current production backend deployment: `9b6e3049-59c5-4d99-977d-45f979e904a3`
   - Current commit: `f7a94a669a5de5c4e483425231cfa12344ba2580`
3. Verify:
   - `/api/v1/health` is `UP` and `database=UP`.
   - Login and a read-only operation succeed.
   - TLS remains encrypted (TLS 1.3) even under `require`.
4. If the certificate path causes startup failure, remove `DB_SSL_ROOT_CERT` or leave it unused while `DB_SSL_MODE=require`.
5. Do not disable SSL enforcement in Supabase as a rollback step.

## 7. Risks and Monitoring

- The CA root expires on `2031-04-26`. Track renewal and add an alert before expiry.
- A hard-coded certificate path can fail startup if the file is missing or unreadable. Validate in the image build and health check.
- Hostname validation depends on `DB_HOST` matching the certificate SAN. Verify after any database host or pooler change.
- Rollback is configuration-only if the certificate file is included in the image, but the rollback path must still be exercised in staging.
- This proposal does not change current production TLS behavior or database data.
