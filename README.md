# Async Task Processor

Proyecto de aprendizaje: una API que recibe tareas pesadas, las encola y las procesa con workers en background, con reintentos, prioridades, tareas programadas, consulta de estado y manejo de errores. Todo el sistema se levanta con Docker Compose.

**Stack:** Spring Boot 3.5, Java 21, PostgreSQL, RabbitMQ, Docker Compose.

## Por qué

`POST /tasks` no debería hacer esperar al cliente mientras se procesa el trabajo pesado. La API valida, persiste la tarea con estado `PENDING` y responde `202 Accepted` con un id — el procesamiento real lo hace un worker asincrono que consume de una cola.

## Arquitectura actual

```mermaid
flowchart LR
    Client([Cliente]) -->|"POST /tasks"| Controller["TaskController"]
    Client -->|"POST /tasks/schedule"| Controller
    Client -->|"GET /tasks/{id}, GET /tasks"| Controller
    Controller --> Service["TaskService"]
    Service -->|"save, status=PENDING"| DB[("Postgres")]
    Service -->|"convertAndSend(id)"| Exchange{{"task.exchange"}}
    Service -->|"convertAndSend(id) + x-delay"| Delayed{{"task.delayed.exchange"}}
    Exchange --> Queue[["task.queue"]]
    Delayed -->|"después del delay"| Queue
    Queue -->|"@RabbitListener"| Worker["TaskWorker<br/>(container worker)"]
    Worker -->|"PROCESSING → DONE/FAILED"| DB
    Cron["PeriodicTaskJob<br/>@Scheduled (container api)"] -->|"createTask()"| Service
    Controller -->|"202 Accepted + id"| Client
```

El mensaje de la cola lleva solo el `id` de la tarea, no el payload — el payload pesado vive en Postgres. Mensajes livianos y estado siempre consultable aunque el worker esté caído.

Reintentos con backoff exponencial vía TTL + Dead Letter Exchange: si el worker falla, el mensaje va a `task.retry` con un TTL creciente (`2^intentos * 10s`); al expirar, vuelve a `task.queue` para reintentarse. Agotados los reintentos, la tarea pasa a `FAILED` (con el error guardado) y el mensaje se publica en `task.dlq`. `GET /tasks/failed` lista las tareas en ese estado.

Colas de prioridad: `task.queue` declarada con `x-max-priority=10`. `POST /tasks` acepta un campo opcional `priority` (0-10, default 0 si no se manda) que se setea en el mensaje vía `MessagePostProcessor` al publicar. Con varios mensajes esperando en la cola, RabbitMQ entrega primero los de mayor prioridad — no reordena mensajes ya entregados ni afecta tareas que llegan cuando la cola está vacía.

Tareas programadas: `POST /tasks/schedule` recibe `{ type, payload, scheduleFor }` con un timestamp ISO-8601 en el futuro, persiste la tarea `PENDING` con `scheduleFor` y publica el id en `task.delayed.exchange`. Ese exchange es de tipo `x-delayed-message` (con `x-delayed-type=direct`) y retiene el mensaje con el header `x-delay` en milisegundos; recién al expirar lo rutea a `task.queue` como un mensaje normal. `task.queue` queda bindeada a los dos exchanges con la misma routing key. Si `scheduleFor` ya pasó o supera `X_DELAY_MAX` (~49,7 días), la API responde `400`.

Además, `PeriodicTaskJob` corre con `@Scheduled` y encola una tarea `type=periodic` llamando al mismo `TaskService.createTask`. El cron se configura con `task.periodic.cron` (default cada 5 minutos; en dev está cada minuto). Es un scheduler en proceso: si la app está apagada, el tick se pierde.

Consulta de estado: `GET /tasks/{id}` devuelve el detalle de una tarea (`id`, `status`, `createdAt`, `scheduleFor`, `tries`, `result`). `GET /tasks?status=PENDING&page=0&size=20` devuelve un `Page<TaskResponse>` paginado con `content`, `totalElements`, `totalPages`, etc.; `status` es opcional y el default es `size=20` ordenado por `createdAt` descendente. `GET /tasks/failed` es un atajo para `status=FAILED`. Con esos GETs se puede seguir el ciclo `PENDING → PROCESSING → DONE/FAILED` sin mirar la base ni los logs.

## Cómo levantarlo

**Full stack (recomendado):** una sola imagen para los cuatro servicios.

```bash
docker compose up -d --build   # api + worker + Postgres + RabbitMQ
```

**Modo local:** solo infraestructura en Docker y la app corriendo desde Maven.

```bash
docker compose up -d postgres rabbitmq
./mvnw spring-boot:run
```

No usar los dos modos a la vez: habría dos workers y dos schedulers. En full stack, `api` corre con el listener de Rabbit apagado y el scheduler prendido; `worker` corre sin servidor web (`SPRING_MAIN_WEB_APPLICATION_TYPE=none`) y con el scheduler apagado (`TASK_PERIODIC_ENABLED=false`). Ambos usan la imagen `async-task-processor:local` y se conectan a `postgres:5432` y `rabbitmq:5672` por nombre de servicio dentro de la red de Compose. `depends_on` espera a los healthchecks de Postgres y Rabbit antes de arrancar la app.

RabbitMQ management UI: http://localhost:15672 (`guest`/`guest`)

Postgres se publica en el puerto **5433** para no chocar con un PostgreSQL local en 5432. Desde el host se conecta con `psql -h localhost -p 5433 -U taskuser -d taskdb` (password `taskpass`). Dentro de la red de Compose el puerto es el `5432`.

```bash
curl -X POST http://localhost:8080/tasks \
  -H "Content-Type: application/json" \
  -d '{"type": "demo", "payload": "hello", "priority": 8}'
```

Programar una tarea para dentro de un minuto:

```bash
curl -X POST http://localhost:8080/tasks/schedule \
  -H "Content-Type: application/json" \
  -d "{\"type\": \"demo\", \"payload\": \"scheduled\", \"scheduleFor\": \"$(date -u -d '+1 minute' '+%Y-%m-%dT%H:%M:%SZ')\"}"
```

Consultar una tarea y listar las fallidas:

```bash
curl http://localhost:8080/tasks/<id>
curl 'http://localhost:8080/tasks?status=FAILED&page=0&size=5'
curl http://localhost:8080/tasks/failed
```

## Estado

Proyecto en curso, construido objetivo por objetivo:

- [x] **Objetivo 1** — API que encola tareas
- [x] **Objetivo 2** — Worker que consume y procesa
- [x] **Objetivo 3** — Reintentos con backoff exponencial
- [x] **Objetivo 4** — Dead Letter Queue
- [x] **Objetivo 5** — Colas de prioridad *(x-max-priority=10)*
- [x] **Objetivo 6** — Tareas programadas *(delayed exchange + job `@Scheduled`)*
- [x] **Objetivo 7** — Endpoint de consulta de estado
- [x] **Objetivo 8** — Dockerizar todo el sistema (API + worker + broker)
- [ ] **Objetivo 9** — Escalar workers + idempotencia
