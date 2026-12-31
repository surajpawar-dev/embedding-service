# Embedding Service

Spring Boot service that turns the chunks of a processed document into vectors and serves
semantic search over them. It reads `document-ready` events from SQS, fetches the chunks from
`rag-document-processing-service`, embeds them with Ollama, stores the vectors in OpenSearch,
keeps job state in PostgreSQL, and announces the result on the `embedding-created` queue.

It does not parse PDFs, chunk text or answer questions. Those steps belong to the other services
of the Document RAG Platform.

## Where it fits

```text
rag-document-processing-service ──► SQS document-ready ──► rag-embedding-service
                                                               │  GET /documents/{id}/chunks
                                                               │  Ollama /api/embed
                                                               │  OpenSearch (k-NN vectors)
                                                               └─► SQS embedding-created
                                                                     └─► processing service marks the document INDEXED

rag-query-service ──► POST /api/v1/embeddings/search ──► top matching chunks
```

| Queue | Direction | Purpose |
| --- | --- | --- |
| `document-ready` | consumed | A document has been chunked and is ready to embed |
| `embedding-created` | published | Embedding finished (or failed) for a document |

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
| Real chunks from the processing service | Run `rag-document-processing-service` on port 8081 (its own README shows how) and set `CHUNK_CLIENT_MODE=document-service` |

With `docker compose --profile app`, the container reaches a processing service on your machine
at `http://host.docker.internal:8081`.

If you switch to Ollama after storing mock vectors, delete the data first
(`docker compose down -v`), because both use the same index.

## Configuration

Settings live in `src/main/resources/application.yml`, with profile overrides in
`application-local.yml` and `application-prod.yml`. Every setting can be overridden with an
environment variable. Copy `.env.example` to `.env` for your own values and load it into your
shell (`set -a; . ./.env; set +a` in bash) or your IDE; `.env` is git-ignored.

| Variable | Default (`local` profile) | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local` | `local` for the local stack, `prod` for real AWS |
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
| `AWS_REGION` | `us-east-1` | SQS region |
| `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` | none | `test` / `test` for LocalStack. In AWS, use an IAM role |
| `AWS_SQS_ENDPOINT` | `http://localhost:4566` | SQS endpoint override. Leave empty in AWS |
| `SQS_LISTENER_ENABLED` | `true` | Read `document-ready` messages |
| `DOCUMENT_READY_QUEUE_URL` | `http://localhost:4566/000000000000/document-ready` | Queue this service reads |
| `EVENT_PUBLISHER_MODE` | `sqs` | `sqs`, or `logging` to only log the result |
| `EMBEDDING_CREATED_QUEUE_URL` | `http://localhost:4566/000000000000/embedding-created` | Queue the result goes to |
| `SQS_WAIT_TIME_SECONDS` / `SQS_VISIBILITY_TIMEOUT_SECONDS` | `20` / `300` | Long polling and how long a message stays hidden while it is worked on |
| `SECURITY_JWT_ENABLED` | `false` (`true` in `prod`) | Require a JWT on the API |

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
./mvnw verify            # compile, unit tests and the format check
./mvnw spotless:apply    # fix formatting (google-java-format, AOSP style)
```

## API

All paths start with `/api/v1/embeddings`.

| Method and path | Purpose |
| --- | --- |
| `POST /documents/{documentId}` | Start or retry embedding for a document |
| `GET /documents/{documentId}/status` | Job status: `totalChunks`, `completedChunks`, `failedChunks`, `status` |
| `POST /events/document-ready` | Same as the SQS event, over HTTP |
| `POST /search` | Semantic search. Body: `query`, `topK` (1 to 50), optional `documentIds` |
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
| Messages pile up in `document-ready-dlq` | Each failed five times. Look at the service log for the cause, then send them again |
| `port is already allocated` from `docker compose up` | Another stack (the parent's, or another service's) uses the same ports. Stop it with `docker compose down` in that folder |

## Higher environments

Run with `SPRING_PROFILES_ACTIVE=prod`. That profile has no local defaults, so it fails fast when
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
  longest embedding job. The IAM role needs `sqs:ReceiveMessage`, `sqs:DeleteMessage`,
  `sqs:ChangeMessageVisibility`, `sqs:GetQueueAttributes` and `sqs:SendMessage`.
- **Security:** JWT validation is on in `prod`. Set
  `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` to your identity provider, or turn it
  off with `SECURITY_JWT_ENABLED=false` only inside a private network.

Watch embedding jobs completed and failed, Ollama latency, OpenSearch bulk latency, search
latency and the dead-letter queue depth. Don't log chunk content or vectors.

More detail: `docs/ARCHITECTURE.md`, `docs/opensearch-index.json` and `docs/postgres-schema.sql`.
