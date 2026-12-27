# Containerized Microservices Lab — Spring Boot, MongoDB and Kafka

This is a small event-driven application for learning containers and persistent storage. It contains two independently built Java/Spring Boot services:

- **order-service** — exposes a REST API, stores orders in MongoDB, and publishes an `order-created` event to Kafka.
- **notification-service** — consumes `order-created` events from Kafka and logs a notification message.

MongoDB and Kafka run as separate containers. Docker Compose creates persistent named volumes for their data. The application is intentionally small so you can inspect logs, networks, health checks and storage behaviour before moving the stack to Kubernetes.

## Architecture

```mermaid
flowchart LR
  Client["curl / REST client"] -->|HTTP :8080| Order["order-service"]
  Order -->|MongoDB protocol| Mongo[("MongoDB")]
  Order -->|publish order-created| Kafka[("Kafka")]
  Kafka -->|consume order-created| Notify["notification-service"]
  Mongo --- MV[("mongo_data volume")]
  Kafka --- KV[("kafka_data volume")]
```

## Prerequisites

- Docker Engine with the Docker Compose plugin (or Docker Desktop).
- Git.
- Java 17 and Maven are optional for running services outside containers; Docker builds the applications inside the build stage.
- At least 3–4 GB RAM available to Docker is recommended.

Check installation:

```bash
docker --version
docker compose version
```

## Start the complete application

Run these commands from the repository's `microservices/` directory:

```bash
docker compose up --build -d
docker compose ps
```

The first build downloads Maven dependencies and container images. Check startup logs:

```bash
docker compose logs -f order-service
docker compose logs -f notification-service
docker compose logs -f kafka
docker compose logs -f mongodb
```

The order service waits for MongoDB and Kafka health checks before starting. Kafka topic creation is configured automatically by the order service's Kafka topic bean.

## Try the API

Create an order:

```bash
curl -i -X POST http://localhost:8080/api/orders \
  -H 'Content-Type: application/json' \
  -d '{"customer":"Asha","item":"Mechanical Keyboard","quantity":1}'
```

Example response (the generated ID will differ):

```json
{
  "id": "65f...",
  "customer": "Asha",
  "item": "Mechanical Keyboard",
  "quantity": 1,
  "status": "CREATED"
}
```

List stored orders:

```bash
curl http://localhost:8080/api/orders
```

A successful POST stores the order in MongoDB and publishes an event to Kafka. Look at the notification consumer:

```bash
docker compose logs -f notification-service
```

You should see a message containing the order ID and customer/item details. Kafka delivery is asynchronous, so allow a moment for the consumer to receive it.

## Container and network inspection

```bash
# List containers and health status
docker compose ps

# Inspect a service
docker compose logs --tail=100 order-service
docker compose exec order-service sh

# Inspect the Compose network
docker network ls
docker network inspect microservices_backend

# Inspect MongoDB
docker compose exec mongodb mongosh -u appuser -p apppassword --authenticationDatabase admin ordersdb
```

Inside the Compose network, applications use service DNS names, not localhost:

- MongoDB: `mongodb:27017`
- Kafka (internal listener): `kafka:29092`

From your host machine, MongoDB is exposed on `localhost:27017` and Kafka's external listener on `localhost:9092`. The sample services use the internal listener.

## Persistent storage: how the mounts work

The Compose file declares two named volumes:

| Volume | Container mount | Purpose |
|---|---|---|
| `mongo_data` | `/data/db` | MongoDB database files |
| `kafka_data` | `/var/lib/kafka/data` | Kafka log segments and metadata |

Named volumes are managed by Docker and survive ordinary container recreation. Removing a container does not remove its named volume.

Useful commands:

```bash
# Show the volumes
docker volume ls

# Inspect the actual host-side mount location
docker volume inspect microservices_mongo_data
docker volume inspect microservices_kafka_data

# Stop and recreate containers; named data volumes remain
docker compose down
docker compose up -d

# WARNING: remove containers AND named volumes (deletes lab data)
docker compose down -v
```

### Use explicit host folders instead of Docker-managed named volumes

If you want to see the data directories directly on your machine, stop the stack and change the two volume declarations in `compose.yaml` from named volumes to bind mounts:

```yaml
services:
  mongodb:
    volumes:
      - ./data/mongodb:/data/db

  kafka:
    volumes:
      - ./data/kafka:/var/lib/kafka/data
```

Then remove the top-level `volumes:` declaration at the bottom of the file (the named-volume declarations are no longer needed), and start again:

```bash
mkdir -p data/mongodb data/kafka
docker compose up -d
```

On Linux, ensure the directories are writable by the user IDs used inside the images. Do not blindly apply `chmod 777`; inspect container logs and image documentation if you hit a permissions error. Docker Desktop manages the host-to-VM file sharing layer for bind mounts.

**Important:** Do not switch between named volumes and bind mounts while assuming the data will appear in the new location. They are separate storage locations. Back up data before changing storage configuration.

## Backup and restore MongoDB data

For a simple logical backup:

```bash
mkdir -p backups
docker compose exec -T mongodb mongodump \
  --username appuser --password apppassword --authenticationDatabase admin \
  --db ordersdb --archive > backups/ordersdb.archive
```

Restore into the running database (this replaces matching collections):

```bash
cat backups/ordersdb.archive | docker compose exec -T mongodb mongorestore \
  --username appuser --password apppassword --authenticationDatabase admin \
  --archive --drop
```

For Kafka, the named volume holds broker data. For a learning environment, keep the volume intact; for production, use a Kafka-aware backup/replication strategy and understand retention and replication settings. A raw copy of a live broker data directory is not a substitute for a consistent backup.

## Stop the application

```bash
# Stop and remove containers/network, preserve named volumes
docker compose down

# Stop and remove containers/network AND delete named volumes/data
docker compose down -v
```

## Run services locally (optional)

The default path is Docker Compose. To run Java services directly on your host, first start only the infrastructure:

```bash
docker compose up -d mongodb kafka
```

Then from each service directory, run:

```bash
mvn spring-boot:run
```

The application configs default to Docker DNS names. For host execution override the environment variables:

```bash
SPRING_DATA_MONGODB_URI='mongodb://appuser:apppassword@localhost:27017/ordersdb?authSource=admin' \
SPRING_KAFKA_BOOTSTRAP_SERVERS=localhost:9092 mvn spring-boot:run
```

For notification-service, use the same Kafka bootstrap override.

## Troubleshooting

**Kafka container is unhealthy or restarting**
- Inspect `docker compose logs kafka`.
- Check that the Kafka data volume is writable and not left with incompatible data from another Kafka image/version.
- Ensure host port 9092 is not already in use.

**Order service cannot connect to Kafka**
- From containers, use `kafka:29092`, not `localhost:9092`.
- Check `docker compose ps` and Kafka logs.

**Mongo authentication failure**
- The URI must include `authSource=admin`, because Compose initializes the configured user in the admin authentication database.
- If you changed Mongo credentials after the volume was initialized, changing environment variables alone does not recreate the user. For this disposable lab, back up first and recreate the volume only if you intend to erase its data.

**Order request fails**
- Check `docker compose logs -f order-service`.
- Confirm MongoDB and Kafka are healthy.
- Inspect the HTTP response and request JSON.

## Learning exercises

1. Stop `notification-service`, create several orders, then start it again. Observe consumer behaviour and discuss consumer offsets.
2. Restart MongoDB and verify orders remain available.
3. Run `docker compose down` and `docker compose up -d`; verify data persists.
4. Compare named volumes with bind mounts by inspecting `docker volume inspect` and the `./data` directory.
5. Stop Kafka, submit an order and inspect the service response/logs. Consider what production-grade retry and outbox patterns would be needed to avoid a database/message dual-write problem.
6. Add a GET endpoint to retrieve one order by ID.
7. Add a second Kafka consumer group and compare delivery behaviour.

## Security note

The credentials in `compose.yaml` are deliberately simple local-lab credentials. Do not use them in production. Use secrets management, non-default credentials, TLS, authentication/authorization, resource limits, backups, monitoring and a multi-node deployment design for real workloads.
