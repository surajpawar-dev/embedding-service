#!/bin/sh
# Creates the local AWS resources the platform needs in LocalStack.
#
#   S3   documents          uploaded PDFs (CORS allows the UI to upload straight to S3)
#   SQS  document-uploaded  upload service    -> processing service
#   SQS  document-ready     processing service -> embedding service
#   SQS  embedding-created  embedding service  -> processing service (marks documents INDEXED)
#
# Every queue has a dead-letter queue (<name>-dlq). A message that fails MAX_RECEIVE_COUNT times
# moves there instead of being retried forever.
set -e

MAX_RECEIVE_COUNT="${MAX_RECEIVE_COUNT:-5}"
BUCKET="${DOCUMENTS_BUCKET:-documents}"

awslocal s3 mb "s3://${BUCKET}" 2>/dev/null || true
awslocal s3api put-bucket-cors --bucket "${BUCKET}" --cors-configuration '{
  "CORSRules": [{
    "AllowedOrigins": ["*"],
    "AllowedMethods": ["GET", "PUT", "POST", "HEAD"],
    "AllowedHeaders": ["*"],
    "ExposeHeaders": ["ETag"],
    "MaxAgeSeconds": 3000
  }]
}'

create_queue_with_dlq() {
  name="$1"
  dlq_url=$(awslocal sqs create-queue --queue-name "${name}-dlq" --query QueueUrl --output text)
  dlq_arn=$(awslocal sqs get-queue-attributes --queue-url "${dlq_url}" \
    --attribute-names QueueArn --query Attributes.QueueArn --output text)
  awslocal sqs create-queue --queue-name "${name}" --attributes "{
    \"VisibilityTimeout\": \"300\",
    \"RedrivePolicy\": \"{\\\"deadLetterTargetArn\\\":\\\"${dlq_arn}\\\",\\\"maxReceiveCount\\\":\\\"${MAX_RECEIVE_COUNT}\\\"}\"
  }" >/dev/null
  echo "created queue ${name} with dead-letter queue ${name}-dlq"
}

create_queue_with_dlq document-uploaded
create_queue_with_dlq document-ready
create_queue_with_dlq embedding-created
