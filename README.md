# Embedding Service

Spring Boot service that turns the chunks of a processed document into vectors and serves
semantic search over them. It reads `document-ready` events from SQS, fetches the chunks from
`groundly-document-processing-service`, embeds them with Ollama, stores the vectors in OpenSearch,
keeps job state in PostgreSQL, and announces the result on the `embedding-created` queue.

It does not parse PDFs, chunk text or answer questions. Those steps belong to the other services
of the Groundly.

## Where it fits

```text
groundly-document-processing-service ──► SQS document-ready ──► groundly-embedding-service
                                                               │  GET /documents/{id}/chunks
                                                               │  Ollama /api/embed
                                                               │  OpenSearch (k-NN vectors)
                                                               └─► SQS embedding-created
                                                                     └─► processing service marks the document INDEXED

groundly-query-service ──► POST /api/v1/embeddings/search ──► top matching chunks
```

| Queue | Direction | Purpose |
| --- | --- | --- |
| `document-ready` | consumed | A document has been chunked and is ready to embed |
| `embedding-created` | published | Embedding finished for a document (`READY`), or failed on its last attempt (`FAILED`, with `errorMessage`) |

A message that fails five times moves to the queue's dead-letter queue (`document-ready-dlq`).
Vectors are written with the id `documentId:chunkId:embeddingModel`, so a repeated event
overwrites the same records instead of creating duplicates.

## Prerequisites

| Tool | Version | Needed for |
| --- | --- | --- |
| JDK | 21 | Building and running from source |
| Maven | none to install | The Maven wrapper (`./mvnw`, `mvnw.cmd`) downloads Maven 3.9 |
| Docker with Docker Compose v2 | Docker 24+ | The local infrastructure |
| curl | any | The smoke test below |

At runtime the service needs PostgreSQL 16, OpenSearch 2.x with the k-NN plugin, an SQS
implementation (LocalStack locally) and, for real embeddings, Ollama with `nomic-embed-text`
pulled. Give Docker at least 4 GB of memory for OpenSearch, and about 8 GB if Ollama runs in
Docker as well.

## Required configuration

Everything this service needs from outside, where it comes from on your machine, and what to
create for a shared environment.

| Resource | Default name | Locally | In AWS (dev, sit, uat, prod) |
| --- | --- | --- | --- |
| SQS queue, consumed | `document-ready` (+ `-dlq`) | Created by LocalStack's init script | Created with the processing service. This service reads it |
| SQS queue, published | `embedding-created` (+ `-dlq`) | Created by the init script | Created with the processing service. This service writes it |
| PostgreSQL 16 database | `embedding` | The `embedding-db` container on port 5434 | An empty database and a user that owns it (Amazon RDS or Aurora PostgreSQL). Flyway creates the tables on startup |
| OpenSearch 2.x with k-NN | index `document_embeddings_v1`, aliases `document_embeddings_read` and `document_embeddings_write` | The `opensearch` container on port 9200. The service creates the index and aliases on startup | Amazon OpenSearch Service (k-NN is built in) or a self-run cluster. The service creates the index if its user may; otherwise create it from `docs/opensearch-index.json` and set `OPENSEARCH_BOOTSTRAP_ENABLED=false` |
| Embedding model | `nomic-embed-text` (768 dimensions) | Not needed with `EMBEDDING_PROVIDER=mock`. For real vectors, `docker compose --profile ollama up -d` | An Ollama server reachable from the service, with the model pulled: `ollama pull nomic-embed-text` |
| Processing service API | `GET /documents/{id}` and `/chunks` | Not needed with `CHUNK_CLIENT_MODE=local` | `groundly-document-processing-service` on an internal address |
| AWS credentials | none | `test` / `test` (LocalStack accepts anything) | An IAM role on the service |
| Auth service | `groundly-auth-service` | Off locally (`SECURITY_JWT_ENABLED=false`). The parent platform turns it on and runs the auth service on port 8084 | `groundly-auth-service` on an internal address. Login is on by default in dev, sit, uat and prod |

Hybrid search also needs a search pipeline, `groundly-hybrid-search`. The service creates it on
startup. On Amazon OpenSearch Service, use version 2.19 or later and give the service's user
permission for `PUT _search/pipeline/*`, or create the pipeline once yourself and leave the
user read-only. On an older cluster, set `SEARCH_HYBRID_TECHNIQUE=normalization` (2.10+) or
`client`.

The index dimension (`EMBEDDING_DIMENSION`) must match the model. If you change the model,
create a new index and embed the documents again.

### Environment variables you must set

| Variable | Locally | In AWS | Meaning |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | optional (`local`) | **required**: `dev`, `sit`, `uat` or `prod` | Picks the settings profile |
| `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` | **required**: `test` / `test` | not set (the IAM role is used) | AWS credentials |
| `AWS_REGION` | optional (`us-east-1`) | **required** | Region of the queues |
| `DOCUMENT_READY_QUEUE_URL` | optional (LocalStack URL) | **required** | Queue it reads |
| `EMBEDDING_CREATED_QUEUE_URL` | optional (LocalStack URL) | **required** | Queue it writes |
| `DOCUMENT_DELETED_QUEUE_URL` | optional (LocalStack URL) | **required** | Queue it reads deleted documents from, to remove their search entries |
| `POSTGRES_HOST` / `POSTGRES_PORT` / `POSTGRES_DB` | optional | **required** | Job database |
| `POSTGRES_USER` / `POSTGRES_PASSWORD` | optional | **required** (from a secret) | Job database login |
| `OPENSEARCH_ENDPOINT` | optional (`http://localhost:9200`) | **required** | OpenSearch address, `https://…` |
| `OPENSEARCH_USERNAME` / `OPENSEARCH_PASSWORD` | not needed | **required** in `prod` | OpenSearch login |
| `EMBEDDING_PROVIDER` | `mock` to run without Ollama | `ollama` (the default) | Real or mock vectors |
| `OLLAMA_BASE_URL` | optional (`http://localhost:11434`) | **required** | Ollama address |
| `CHUNK_CLIENT_MODE` | `local` to run without the processing service | `document-service` (the default) | Where chunks come from |
| `DOCUMENT_SERVICE_BASE_URL` | optional (`http://localhost:8081`) | **required** | Processing service address |
| `SECURITY_JWT_ISSUER_URI` | not needed | **required** while login is on | The auth service's `AUTH_ISSUER`, for example `https://auth.internal.example.com` |
| `AUTH_TOKEN_URI` / `AUTH_CLIENT_SECRET` | not needed | **required** while login is on | The auth service's `/oauth2/token` and the `embedding-service` secret (from a secret store) |
| `AWS_SQS_ENDPOINT` | LocalStack URL | **leave empty** | Endpoint override, for LocalStack only |

Everything else in [Configuration](#configuration) has a working default.

### Create the resources

The two queues come from the processing service's setup, and the parent repository's README has
one script that creates the AWS resources for all services.

Database, as the PostgreSQL admin user:

```sql
CREATE USER embedding WITH PASSWORD '<strong password>';
CREATE DATABASE embedding OWNER embedding;
```

IAM policy for this service's role (replace the region and account id):

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["sqs:ReceiveMessage", "sqs:DeleteMessage", "sqs:ChangeMessageVisibility"],
      "Resource": "arn:aws:sqs:us-east-1:<account-id>:document-ready"
    },
    {
      "Effect": "Allow",
      "Action": "sqs:GetQueueAttributes",
      "Resource": [
        "arn:aws:sqs:us-east-1:<account-id>:document-ready",
        "arn:aws:sqs:us-east-1:<account-id>:document-ready-dlq"
      ]
    },
    {
      "Effect": "Allow",
      "Action": "sqs:SendMessage",
      "Resource": "arn:aws:sqs:us-east-1:<account-id>:embedding-created"
    }
  ]
}
```

On Amazon OpenSearch Service, map this service's user or role to a role that can create the
index and aliases and read and write documents in them.

## Quick start

### Option 1: run the whole platform (recommended)

From the parent `document-rag-platform` folder:

```bash
docker compose up -d --build
```

This service is then on http://localhost:8082. The parent README explains the rest of the stack.

### Option 2: run this service on its own

This folder has its own `docker-compose.yml` with only what this service needs: LocalStack
(the SQS queues, created by `localstack/init/ready.d/init-aws.sh`), OpenSearch on 9200 and
PostgreSQL on 5434. Ollama is optional and sits behind a profile.

1. Start the infrastructure:

   ```bash
   docker compose up -d
   docker compose ps      # wait until localstack, opensearch and embedding-db show "healthy"
   ```

2. Run the service from source with the `local` profile (the default). Mock embeddings and
   built-in sample chunks mean you need neither Ollama nor the processing service yet.

   Linux or macOS:

   ```bash
   export AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test
   export EMBEDDING_PROVIDER=mock CHUNK_CLIENT_MODE=local
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```

   Windows PowerShell:

   ```powershell
   $env:AWS_ACCESS_KEY_ID = "test"; $env:AWS_SECRET_ACCESS_KEY = "test"
   $env:EMBEDDING_PROVIDER = "mock"; $env:CHUNK_CLIENT_MODE = "local"
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```

   To run the service in Docker too, instead of from source:
   `docker compose --profile app up -d --build`. The container uses the same mock defaults.

3. Check it is up: `curl http://localhost:8082/actuator/health`.

4. Follow [Test it](#test-it).

5. Stop everything and delete the data: `docker compose down -v`.

### Using real embeddings and real chunks

Each of these can be switched on by itself:

| To use | Do this |
| --- | --- |
| Real Ollama embeddings | `docker compose --profile ollama up -d` (pulls `nomic-embed-text` once), or run Ollama yourself and `ollama pull nomic-embed-text`. Then set `EMBEDDING_PROVIDER=ollama` |
| Real chunks from the processing service | Run `groundly-document-processing-service` on port 8081 (its own README shows how) and set `CHUNK_CLIENT_MODE=document-service` |

With `docker compose --profile app`, the container reaches a processing service on your machine
at `http://host.docker.internal:8081`.

If you switch to Ollama after storing mock vectors, delete the data first
(`docker compose down -v`), because both use the same index.

## How search works

`POST /api/v1/embeddings/search` runs one of two modes:

- **vector**: the question is embedded and OpenSearch returns the nearest chunks (k-NN).
- **hybrid** (default): the same k-NN search plus a keyword (BM25) search on the chunk text,
  title and section. The two lists are merged by rank with reciprocal rank fusion, so a chunk
  found by both comes first. Keyword search catches exact codes, names and numbers (an invoice
  number, a clause id) that embeddings often miss.

On startup the service creates the `groundly-hybrid-search` search pipeline. If OpenSearch refuses
it, the service logs a warning and merges the two lists itself, with the same result. Set
`SEARCH_MODE=vector` to switch hybrid search off.

## Configuration

Settings live in `src/main/resources/application.yml`, with profile overrides in
`application-local.yml`, `application-cloud.yml` (shared by dev, sit, uat and prod) and one small file per environment. Every setting can be overridden with an
environment variable. Copy `.env.example` to `.env` for your own values and load it into your
shell (`set -a; . ./.env; set +a` in bash) or your IDE; `.env` is git-ignored.

| Variable | Default (`local` profile) | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local` | `local` for the local stack, `dev`, `sit`, `uat` or `prod` for a shared environment |
| `SERVER_PORT` | `8082` | HTTP port |
| `POSTGRES_HOST` / `POSTGRES_PORT` / `POSTGRES_DB` | `localhost` / `5434` / `embedding` | Job database |
| `POSTGRES_USER` / `POSTGRES_PASSWORD` | `embedding` / `embedding` | Job database credentials |
| `EMBEDDING_PROVIDER` | `ollama` | `ollama` for real vectors, `mock` for fixed test vectors |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama address |
| `OLLAMA_EMBEDDING_MODEL` | `nomic-embed-text` | Embedding model |
| `EMBEDDING_DIMENSION` | `768` | Vector size. Must match the model and the index |
| `EMBEDDING_BATCH_SIZE` | `32` | Chunks per Ollama call |
| `CHUNK_CLIENT_MODE` | `document-service` | `document-service` fetches real chunks, `local` returns one sample chunk per document |
| `DOCUMENT_SERVICE_BASE_URL` | `http://localhost:8081` | Processing service address |
| `VECTOR_STORE_MODE` | `opensearch` | `opensearch`, or `in-memory` for tests |
| `JOB_STORE_MODE` | `jpa` | `jpa` (PostgreSQL), or `in-memory` for tests |
| `OPENSEARCH_ENDPOINT` | `http://localhost:9200` | OpenSearch address |
| `OPENSEARCH_USERNAME` / `OPENSEARCH_PASSWORD` | `admin` / `admin` | Ignored when OpenSearch security is off, as in the local compose |
| `OPENSEARCH_INDEX_NAME` | `document_embeddings_v1` | Index created on startup, behind the `document_embeddings_read` and `document_embeddings_write` aliases |
| `SEARCH_MODE` | `hybrid` | `hybrid` (keyword + vector) or `vector` (vector only). A request can ask for either |
| `SEARCH_HYBRID_TECHNIQUE` | `rrf` | How the two result lists are merged: `rrf` (OpenSearch 2.19+ search pipeline), `normalization` (2.10+ pipeline, weighted scores) or `client` (merged in this service, any version) |
| `SEARCH_HYBRID_PIPELINE` | `groundly-hybrid-search` | Search pipeline the service creates or updates on startup |
| `SEARCH_HYBRID_RANK_CONSTANT` | `60` | The `k` in 1 / (k + rank). Higher values flatten the difference between ranks |
| `SEARCH_HYBRID_KEYWORD_WEIGHT` | `0.3` | Keyword share of the score with `normalization`; vector gets the rest |
| `SEARCH_HYBRID_CANDIDATES` | `50` | Hits taken from each side before merging |
| `AWS_REGION` | `us-east-1` | SQS region |
| `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` | none | `test` / `test` for LocalStack. In AWS, use an IAM role |
| `AWS_SQS_ENDPOINT` | `http://localhost:4566` | SQS endpoint override. Leave empty in AWS |
| `SQS_LISTENER_ENABLED` | `true` | Read `document-ready` messages |
| `DOCUMENT_READY_QUEUE_URL` | `http://localhost:4566/000000000000/document-ready` | Queue this service reads |
| `EVENT_PUBLISHER_MODE` | `sqs` | `sqs`, or `logging` to only log the result |
| `EMBEDDING_CREATED_QUEUE_URL` | `http://localhost:4566/000000000000/embedding-created` | Queue the result goes to |
| `DOCUMENT_DELETED_QUEUE_URL` | `http://localhost:4566/000000000000/document-deleted` | Deleted documents; their vectors and job records are removed |
| `SQS_WAIT_TIME_SECONDS` / `SQS_VISIBILITY_TIMEOUT_SECONDS` | `20` / `300` | Long polling and how long a message stays hidden while it is worked on |
| `SQS_RETRY_BASE_DELAY_SECONDS` / `SQS_RETRY_MAX_DELAY_SECONDS` | `10` / `120` | Wait before a failed job is tried again: 10s, 20s, 40s, 80s, then 120s |
| `SQS_MAX_RECEIVE_COUNT` | `5` | Attempts before giving up. Must match `maxReceiveCount` in the queue's redrive policy |
| `SECURITY_JWT_ENABLED` | `false` (`true` in dev, sit, uat and prod) | Require a token from `groundly-auth-service` on every API call. Health and API docs stay open |
| `SECURITY_JWT_ISSUER_URI` | `http://localhost:8084` | Expected `iss` claim. Must equal `AUTH_ISSUER` on the auth service |
| `SECURITY_JWT_JWK_SET_URI` | `<issuer>/.well-known/jwks.json` | Where the public keys are, when the issuer address is not reachable from this service (in Docker, `http://auth-service:8080/.well-known/jwks.json`) |
| `SECURITY_JWT_AUDIENCE` | `groundly` | Expected `aud` claim |
| `AUTH_TOKEN_URI` | `http://localhost:8084/oauth2/token` | Where this service gets its own token |
| `AUTH_CLIENT_ID` / `AUTH_CLIENT_SECRET` | `embedding-service` / empty | This service's account on the auth service. With an empty secret, calls go out without a token |
| `QUERY_CACHE_ENABLED` | `false` | Keep the embedding of each search question in Redis, so a repeated question skips the model call |
| `QUERY_CACHE_TTL` | `1h` | How long a cached question embedding is kept |
| `QUERY_CACHE_KEY_PREFIX` | `groundly:query-embedding:` | Prefix of the Redis keys |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | `localhost` / `6379` / empty | Redis for the cache. Only used while the cache is on |

## Login

With `SECURITY_JWT_ENABLED=true`, every API call needs `Authorization: Bearer <token>` with a
token signed by `groundly-auth-service`. Calls come from the query service (the person's token, passed on). Outgoing calls: Its own service token, to read chunks from the processing service.

The service checks the signature against the auth service's public keys (fetched on the first
request and cached, so startup does not wait for the auth service), the expiry, the issuer and
the audience. Health checks, metrics and the API docs stay open.

```bash
TOKEN=$(curl -s -X POST http://localhost:8084/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@groundly.local","password":"admin12345"}' | jq -r .accessToken)
```

Then add `-H "Authorization: Bearer $TOKEN"` to the requests below. With login off (the local
default) the requests work as they are.

### Whose documents a search returns

Each chunk carries the id of the person who uploaded its document (`ownerId`, the `sub` of their
token), and the vector index stores it. A search made with a person's token only returns chunks
they own. Admins and other services see every document, and so does everyone while login is off.
Chunks embedded before owners were recorded have no owner, so only admins and services find
them. Upload such a document again to make it searchable for its owner.

An index created by an older version gets the new `ownerId` field at startup.

A teammate can share a collection with you to read. When a search names documents, this service
asks the processing service which of them you may read (`POST /documents/readable`), sending
your own token so the answer is about you. Chunks of those documents are then returned along with
your own. If that check fails, the search keeps to your own documents. Searches that name no
documents only cover your own.

## Question cache

Turn the cache on with Redis running:

```bash
QUERY_CACHE_ENABLED=true docker compose --profile cache up -d
```

The key is a SHA-256 hash of the question and the model, so Redis never holds what someone asked.
If Redis cannot be reached, searches carry on and call the model, and the
`groundly_query_embedding_cache_total{result="error"}` metric goes up. Hits and misses are counted the
same way.

## Test it

With the service running as in Option 2 (bash; on Windows use Git Bash or WSL):

```bash
DOC=$(uuidgen)

# 1. Send the event the processing service would send
docker compose exec localstack awslocal sqs send-message \
  --queue-url http://localhost:4566/000000000000/document-ready \
  --message-body "{\"documentId\":\"$DOC\",\"checksum\":\"test\",\"chunkCount\":1,\"readyAt\":\"2026-01-01T00:00:00Z\"}"

# 2. A few seconds later the job is READY
curl -s http://localhost:8082/api/v1/embeddings/documents/$DOC/status

# 3. Search finds the chunk
curl -s -X POST http://localhost:8082/api/v1/embeddings/search \
  -H 'Content-Type: application/json' -d '{"query":"hello","topK":3}'

# 4. The result event is waiting on embedding-created
docker compose exec localstack awslocal sqs get-queue-attributes \
  --queue-url http://localhost:4566/000000000000/embedding-created \
  --attribute-names ApproximateNumberOfMessages
```

You can also start a job without SQS: `curl -s -X POST http://localhost:8082/api/v1/embeddings/documents/$DOC`.

## Build, test and format

```bash
./mvnw verify                                  # format check, unit and integration tests, coverage gate
./mvnw spotless:apply                          # fix formatting (google-java-format, AOSP style)
./mvnw org.owasp:dependency-check-maven:check  # known-vulnerability scan (set NVD_API_KEY)
```

`verify` runs the integration tests with Testcontainers, so Docker must be running. It fails when
coverage drops below 80% of lines or 65% of branches. The report is in `target/site/jacoco/`.

GitHub Actions (`.github/workflows/ci.yml`) runs on every pull request and every push to `main`,
`dev`, `sit`, `uat` and `prod`:

- `verify`, an upload of the coverage report and a Docker image build
- on `main`, `dev`, `sit`, `uat` and `prod`, the image is published as
  `ghcr.io/surajpawar-dev/groundly-embedding-service:<branch>-<run number>` (such as `dev-42`), plus
  `sha-<commit>` and `<branch>` for the newest. Deploy the numbered tag, so a rollback is picking
  the previous number
- the dependency scan, which fails on a known vulnerability scored 7 or higher and also runs
  every Monday. A checked finding that does not apply goes in `dependency-check-suppressions.xml`
  with a note and a review date
- a Sonar analysis, when the repository has a `SONAR_TOKEN` secret and a `SONAR_HOST_URL`
  variable

## API

All paths start with `/api/v1/embeddings`.

| Method and path | Purpose |
| --- | --- |
| `POST /documents/{documentId}` | Start or retry embedding for a document |
| `GET /documents/{documentId}/status` | Job status: `totalChunks`, `completedChunks`, `failedChunks`, `status` |
| `POST /events/document-ready` | Same as the SQS event, over HTTP |
| `POST /search` | Search. Body: `query`, `topK` (1 to 100), optional `documentIds`, optional `mode` (`vector` or `hybrid`, default from `SEARCH_MODE`) and optional `keywordQuery` (the words for the keyword side; `query` when empty). The response names the `mode` it used |
| `POST /` and `POST /batch` | Embed and store one chunk, or a list of chunks, sent in the request |
| `GET /{chunkId}` / `DELETE /{chunkId}` | Read or delete one stored vector |

Also: `GET /api/v1/status/{documentId}`, `GET /api/v1/health`, and the actuator endpoints
`/actuator/health`, `/actuator/prometheus` and `/actuator/metrics`.

Search request:

```json
{
  "query": "What are the cancellation terms?",
  "topK": 5,
  "documentIds": ["bde09e5d-608d-43ad-9048-6dce424fcad0"]
}
```

`embedding-created` event:

```json
{
  "eventType": "EMBEDDING_CREATED",
  "documentId": "bde09e5d-608d-43ad-9048-6dce424fcad0",
  "embeddingJobId": "…",
  "embeddingIds": ["…"],
  "chunkIds": ["…"],
  "embeddingModel": "nomic-embed-text",
  "embeddingDimension": 768,
  "status": "COMPLETED",
  "createdAt": "2026-08-03T14:31:00Z",
  "correlationId": "…"
}
```

## Tracing and metrics

- **Traces:** spans go over OTLP when `TRACING_EXPORT_ENABLED=true`, to
  `OTLP_TRACING_ENDPOINT` (default `http://localhost:4318/v1/traces`).
  `TRACING_SAMPLING_PROBABILITY` (default `1.0`) sets the share of requests traced.
- **What is traced:** calls to other services carry the trace on. Health checks, metric scrapes
  and login checks are left out. Each document-ready message gets its own span and timer, `groundly.sqs.message`, tagged with the queue and `document.id`.
- **Logs:** each log line shows `[traceId-spanId]`.
- **Metrics:** Prometheus metrics are at `/actuator/prometheus`, with a latency histogram for
  every endpoint.

The platform repo runs Jaeger, Prometheus and a Grafana dashboard with
`docker compose --profile observability up -d`.

## Troubleshooting

| What you see | What to check |
| --- | --- |
| `Connection to localhost:5434 refused` | The database is not running: `docker compose up -d embedding-db` |
| `Unable to load credentials from any of the providers` | Set `AWS_ACCESS_KEY_ID=test` and `AWS_SECRET_ACCESS_KEY=test` for LocalStack |
| `QueueDoesNotExist` | LocalStack's init script did not run. Check `docker compose logs localstack` for the `created queue` lines. On Windows, make sure the script has LF line endings |
| Job `FAILED` with a connection error to `localhost:11434` | Ollama is not running, or the model is not pulled. Use `EMBEDDING_PROVIDER=mock`, or start the `ollama` profile |
| Job `FAILED` with a connection error to `localhost:8081` | The processing service is not running. Use `CHUNK_CLIENT_MODE=local`, or start it |
| `mapper_parsing_exception` or a dimension error from OpenSearch | `EMBEDDING_DIMENSION` does not match the model or the existing index. Delete the local data with `docker compose down -v` |
| OpenSearch container keeps restarting | Give Docker at least 4 GB of memory. On Linux, run `sudo sysctl -w vm.max_map_count=262144` |
| Log says `Could not create search pipeline` | OpenSearch is older than 2.19 (for `rrf`) or 2.10 (for `normalization`), or its user may not create pipelines. Hybrid search still works, merged in the service. Set `SEARCH_HYBRID_TECHNIQUE=client` to silence the warning, or `normalization` on 2.10 to 2.18 |
| Hybrid results look the same as vector results | Check the response's `mode`. Short questions with no rare words gain little from keyword search; codes, names and numbers gain the most |
| Messages pile up in `document-ready-dlq` | Each failed five times. Look at the service log for the cause, then send them again |
| `port is already allocated` from `docker compose up` | Another stack (the parent's, or another service's) uses the same ports. Stop it with `docker compose down` in that folder |
| `401` on every call | Login is on and the token is missing, expired (15 minutes by default) or from another issuer. Sign in again, and check that `SECURITY_JWT_ISSUER_URI` and `SECURITY_JWT_AUDIENCE` match `AUTH_ISSUER` and `AUTH_AUDIENCE` on the auth service |
| Job `FAILED` with `401` from the processing service | Login is on there but this service has no token. Set `AUTH_CLIENT_SECRET` to the `embedding-service` secret of the auth service |

## Higher environments

Run with `SPRING_PROFILES_ACTIVE` set to `dev`, `sit`, `uat` or `prod`. Each starts from the `cloud` profile and then reads its settings file from S3 (see `config/s3` in the platform repo). The `cloud` profile has no local defaults, so it fails fast when
any of these is missing: `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`,
`POSTGRES_PASSWORD`, `DOCUMENT_SERVICE_BASE_URL`, `OLLAMA_BASE_URL`, `OPENSEARCH_ENDPOINT`,
`OPENSEARCH_USERNAME`, `OPENSEARCH_PASSWORD`, `AWS_REGION`, `DOCUMENT_READY_QUEUE_URL` and
`EMBEDDING_CREATED_QUEUE_URL`. Leave `AWS_SQS_ENDPOINT` empty.

- **PostgreSQL:** one database per environment, TLS on, backups on. Flyway runs the migrations
  in `src/main/resources/db/migration` at startup.
- **OpenSearch:** k-NN enabled, TLS on. Keep one embedding model per index; if the model or the
  dimension changes, create a new index and embed the documents again.
- **Ollama:** reachable on an internal address, with enough CPU or GPU for the queue volume.
- **SQS:** a dead-letter queue on `document-ready`, and a visibility timeout longer than the
  longest embedding job. A failed job is retried with a growing wait (10s, 20s, 40s …, at most
  `SQS_RETRY_MAX_DELAY_SECONDS`), not after the full visibility timeout. On the last attempt
  (`SQS_MAX_RECEIVE_COUNT`, keep it equal to the redrive policy's `maxReceiveCount`) the service
  publishes a `FAILED` event so the processing service marks the document failed, and SQS moves
  the message to the dead-letter queue. The IAM permissions are under
  [Required configuration](#required-configuration).
- **Login:** on by default in dev, sit, uat and prod. Set `SECURITY_JWT_ISSUER_URI` (and
  `SECURITY_JWT_JWK_SET_URI` if the issuer address is not reachable from here) to
  `groundly-auth-service`, and `AUTH_CLIENT_SECRET` to this service's secret. Turn it off with
  `SECURITY_JWT_ENABLED=false` only inside a private network.

Watch embedding jobs completed and failed, Ollama latency, OpenSearch bulk latency, search
latency and the dead-letter queue depth. Don't log chunk content or vectors.

More detail: `docs/ARCHITECTURE.md`, `docs/opensearch-index.json` and `docs/postgres-schema.sql`.
