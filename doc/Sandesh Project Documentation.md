# Sandesh Project Documentation

> Source-oriented technical reference for the repository as inspected on 2026-12-06. Implementation claims below describe the checked-in source. Recommendations and architectural inferences are labeled as such. No application source files were changed for this document.

## Contents

1. [Part 1 — Project Fundamentals](#part-1--project-fundamentals)
2. [Part 2 — Requirements and Features](#part-2--requirements-and-features)
3. [Part 3 — Complete Technology Stack](#part-3--complete-technology-stack)
4. [Part 4 — Complete System Architecture](#part-4--complete-system-architecture)
5. [Part 5 — Project Structure and Navigation](#part-5--project-structure-and-navigation)
6. [Part 6 — Backend Architecture Deep Dive](#part-6--backend-architecture-deep-dive)
7. [Part 7 — Frontend Architecture Deep Dive](#part-7--frontend-architecture-deep-dive)
8. [Part 8 — API Reference](#part-8--api-reference)
9. [Part 9 — Database Schema and Data Model](#part-9--database-schema-and-data-model)
10. [Part 10 — Redis, Events, and Background Processing](#part-10--redis-events-and-background-processing)
11. [Part 11 — Authentication and Security](#part-11--authentication-and-security)
12. [Part 12 — Complete Feature Workflows](#part-12--complete-feature-workflows)
13. [Part 13 — Reliability, Errors, and Failure Scenarios](#part-13--reliability-errors-and-failure-scenarios)
14. [Part 14 — Performance and Scalability](#part-14--performance-and-scalability)
15. [Part 15 — Testing and Quality Assurance](#part-15--testing-and-quality-assurance)
16. [Part 16 — Docker, Infrastructure, and Deployment](#part-16--docker-infrastructure-and-deployment)
17. [Part 17 — Engineering Concepts in Sandesh](#part-17--engineering-concepts-in-sandesh)
18. [Part 18 — Architectural Decisions and Trade-offs](#part-18--architectural-decisions-and-trade-offs)
19. [Part 19 — End-to-End Application Lifecycle](#part-19--end-to-end-application-lifecycle)
20. [Part 20 — Interview Preparation and Summary](#part-20--interview-preparation-and-summary)

## Part 1 — Project Fundamentals

### What Sandesh is

Sandesh is a browser-based messaging application. A person creates an account, discovers users, sends or accepts connection requests, and then starts a one-to-one or group conversation. Conversations contain text messages and system activity messages. The web client uses ordinary HTTP requests for durable operations and WebSocket/STOMP for realtime updates and typing indicators.

The system addresses a common communication need: keeping conversations, participants, message history, and delivery/read state available in one place, while giving connected users prompt updates. PostgreSQL stores the durable account and conversation data. Redis helps distribute work and transient realtime events between backend instances.

### People and use cases

The implemented UI suggests individual users and small groups as its intended audience. Examples include coordinating plans, chatting with connected people, and searching earlier text. The repository does not define an organization, compliance, enterprise, or multi-tenant product model.

### Main capabilities

- Account registration and login using email or username.
- Searchable user directory and connection requests.
- Direct chats gated on a connected relationship; group creation and management.
- Text messages with optimistic display, retry, history sync, and text search.
- Message sent/delivered/read indicators, unread counts, and typing status.
- Realtime conversation and membership updates.

### Scope and limits

The current product is a single Spring Boot application plus a React/Vite browser application, PostgreSQL, and Redis. It supports `TEXT` and `SYSTEM` message types; there is no implemented attachment, media upload, voice/video calling, end-to-end encryption, push-notification, administrative moderation, or external identity provider flow in the inspected source. There is no explicit account recovery, password reset, email verification, or refresh-token flow. These are codebase observations, not product commitments.

### Alternatives and architectural approaches

Messaging apps can use a simple database-backed REST design, a broker-driven event platform, or a hybrid. Sandesh is hybrid: REST/JPA provides durable CRUD and synchronization; Redis Streams provides a durable internal event handoff; Pub/Sub plus STOMP provides low-latency fanout. Kafka, a managed messaging service, or a single-process in-memory design are alternatives with different operational costs and delivery semantics (see Part 18). The repository does not claim that one design is universally superior.

## Part 2 — Requirements and Features

### Feature implementation matrix

| Feature | Frontend | Backend | Database/Redis | Status |
|---|---|---|---|---|
| Register/login | `RegisterPage`, `LoginPage`, `AuthProvider` | `AuthController`, `AuthService`, JWT filter | `users`; no Redis dependency | Implemented |
| User search | Discover/create dialogs | `UserController`, `UserDirectoryService` | PostgreSQL query, max 50 results | Implemented |
| Connection requests | Discover and Requests pages | `ConnectionRequestController/Service` | `connection_requests` | Implemented |
| Direct conversations | Chat creation dialog | `ConversationService` | `conversations`, members | Implemented; requires connected users |
| Group conversations | Create/manage dialogs | `ConversationService`, `MembershipService` | conversation/member/message/outbox rows | Implemented |
| Add/remove members, rename, leave, delete | Management dialog | conversation routes/service | membership and event rows | Implemented with owner/admin rules |
| Send text messages | Composer, optimistic state, retry | `MessageController`, `MessageService` | message, receipt, outbox; Redis rate limit | Implemented |
| History/reconnect sync | `syncMessages`, reconnect callback | `MessageQueryService` | ordered sequence query in PostgreSQL | Implemented; bounded page size |
| Delivery/read receipts | Message bubble status, read acknowledgments | `ReceiptService` | `message_receipts`, member read cursor | Implemented |
| Typing indicator | STOMP publish and indicator | `ChatWebSocketController`, `TypingService` | Redis Pub/Sub only | Implemented; transient |
| Message search | Search dialog | `MessageSearchController/Service` | PostgreSQL substring `LIKE` query | Implemented; bounded results |
| Realtime delivery | STOMP user queue subscription | outbox worker, Redis publisher/subscriber | Redis Stream + Pub/Sub | Implemented; durable history remains PostgreSQL |
| Rate limiting | Displays 429 message | `RateLimitService` | Redis minute bucket; local fallback | Implemented with per-process fallback limitation |
| Tests | None found in source test paths | None found in source test paths | — | Not evidenced in repository |

### Feature behaviors and rules

**Accounts.** Registration requires display name (up to 80), username (3–40 alphanumeric/underscore), email, and password (8–72). Email and username are normalized to lowercase in the entity. Passwords are BCrypt encoded. Login accepts email or username in the request field called `email`. Duplicate checks return conflict; database uniqueness remains the final guard against a concurrent duplicate.

**Directory and connections.** User search excludes the current user and returns at most 50. A canonical low/high UUID pair and unique constraint ensure one request row per pair. The recipient may accept/reject; only the requester may cancel. A pending request sent in the opposite direction connects the pair. Rejected/cancelled pairs may request again. Direct conversation creation requires an existing connected relationship.

**Conversations.** A direct conversation has exactly two distinct members, including creator. A group has at least three members including creator. Duplicate direct conversations are returned rather than recreated. The creator is `OWNER`; initial others are `MEMBER`. Owner/admin may manage group membership and title. An owner cannot be removed. A member can leave using normal delete; only a group owner can permanently delete for everyone. Group creation, membership, and title changes create system messages and/or conversation events.

The add-member request accepts a role field. The frontend sends `MEMBER`, but the backend service uses the requested role after checking that the actor is a manager; it does not narrow requested roles to `MEMBER`. An authorized manager can therefore assign another role through the API. Review this if the intended policy reserves owner/admin grants.

**Messages.** A send requires conversation membership, a nonblank body of at most 4,000 characters, and a client message ID of at most 100 characters. The `(sender_id, client_message_id)` key makes retries idempotent: same ID and same conversation/content returns the prior message; reuse for different content/conversation is a conflict. A conversation row is locked before allocating the next sequence. The server persists message, recipient receipts, and outbox event in one transaction. Send rate is configured by `SANDESH_RATE_LIMIT_MESSAGES_PER_MINUTE` (default 60 per fixed UTC epoch-minute bucket).

**History, unread, and receipts.** Initial history returns the latest messages (default 50 at API boundary, clamped 1–100), ordered ascending for display. `afterSequence > 0` returns newer messages and a cursor/has-more indication. UI sync uses the cursor after reconnect. The UI marks visible loaded incoming messages `READ`; backend receipt updates are monotonic (`READ` implies delivered). Sender state is the least advanced state among receipts of current conversation members. Unread counts compare incoming `TEXT` message sequence against member `last_read_sequence`; system messages are excluded.

**Typing/search.** Typing events are sent over authenticated STOMP `/app/conversations/{id}/typing`, membership-checked, and fanned out to other current members. Event payload advertises a five-second expiry; the frontend has a short local timeout. Search is case-insensitive substring matching on message content, limited to 50 results by the service. Search results only include conversations where the user is currently a member.

## Part 3 — Complete Technology Stack

| Technology | Role in this repository | Alternatives and trade-offs |
|---|---|---|
| Java 25 | Backend language (`backend/pom.xml`) | Mature JVM ecosystem and static typing; newer runtime availability can constrain hosting environments. |
| Spring Boot 4.1.1 | Application bootstrap and auto-configuration | Fast integration of web, security, JPA, Redis, WebSocket, validation; framework conventions add learning/configuration complexity. |
| Spring MVC | JSON REST controllers | Simple request/response APIs; realtime still requires another protocol. |
| Spring Data JPA / Hibernate | Entity persistence and repository queries | Productive relational mapping; query behavior and N+1 patterns need attention. Hibernate schema mode is `validate`; migrations own schema changes. |
| PostgreSQL 16 (Compose image) | Durable relational store | Constraints, transactions, locking and joins suit related chat data. MongoDB could simplify some document-shaped payloads but would complicate relational constraints and transactional coordination. |
| Flyway | SQL migrations under `backend/src/main/resources/db/migration` | Explicit, reviewable schema evolution; migration history must remain compatible with deployed databases. |
| Redis 7 | Rate counters, Streams, Pub/Sub | Low-latency primitives. Redis Streams differs from Pub/Sub: Streams retain records and support consumer groups; Pub/Sub is ephemeral. Redis alone does not replace the durable message database. |
| Spring WebSocket + STOMP | Browser realtime endpoint, user destinations and typing | Convenient destination model; raw WebSocket would require custom message routing, while REST polling is simpler but less immediate. |
| React 18, React Router 6 | SPA views, local UI state, routes | Component model and mature ecosystem; current stores are React hooks/local state rather than a global state library. |
| Vite 6 | Frontend dev server, proxy, production build | Quick local feedback; current repository does not include a frontend container or static hosting configuration. |
| `@stomp/stompjs` 7 | STOMP client, reconnect and subscriptions | Browser protocol client; delivery still depends on application-level history sync. |
| Maven wrapper | Java build/dependency management | Reproducible Maven invocation; wrapper needs compatible Java and dependency access. |
| Docker Compose | Local PostgreSQL, pgAdmin, Redis | Convenient local dependencies; it does not containerize the application itself. |
| JJWT 0.13.0, BCrypt | Signed access tokens and password hashes | Stateless auth avoids server session storage; revocation is limited without a token denylist/shorter flow. BCrypt cost configured as 12. |
| Jakarta Validation | DTO input constraints | Rejects malformed input at the API boundary; business rules still live in services. |
| Micrometer + Prometheus registry, Actuator | Metrics export dependency and health/info endpoints | Gives standard instrumentation integration; repository has no scrape/deployment setup or dashboard definition. |
| Lombok | Constructor/getter boilerplate reduction | Shorter source; generated members are less visible in IDE-less reading. |

The dependency list does not include a test framework or frontend test runner. No metrics measurements or performance numbers are claimed here.

### Selected comparison: Redis Streams, Pub/Sub, Kafka

| Option | Persistence/consumer behavior | Fit in current flow |
|---|---|---|
| Redis Streams | Retained records, consumer groups, pending entries, ack and reclaim | Used between outbox publisher and delivery workers. |
| Redis Pub/Sub | Live channel broadcast; disconnected subscribers miss events | Used to fan events to app instances; PostgreSQL sync repairs client gaps. |
| Kafka | Separate distributed log with partitioning and mature replay/operations | Not present. Could be considered for larger event volume or independent consumer ecosystems, with added operations. |

These descriptions compare general technology behavior; they are not recorded historical decision notes.

## Part 4 — Complete System Architecture

Sandesh is a **modular monolith backend**: controllers, business services, repositories, security, and event processing are modules in one Spring Boot process. PostgreSQL and Redis are separate services. The browser client is a separate application. It is not a set of independently deployed domain microservices. Multiple backend instances are an architectural possibility supported in part by Redis fanout and outbox locking, but no deployment topology is supplied.

### High-Level System Architecture

```mermaid
flowchart LR
  Browser[React browser app]
  API[Spring Boot application\nREST + STOMP + scheduled workers]
  DB[(PostgreSQL\nusers, conversations, messages, outbox)]
  Stream[(Redis Stream\nsandesh:message-events)]
  Channel[(Redis Pub/Sub\nsandesh:realtime)]
  Browser -->|HTTPS/JSON REST| API
  Browser <-->|WSS/STOMP| API
  API <-->|JPA / SQL| DB
  API -->|publish outbox events| Stream
  Stream -->|consumer group| API
  API -->|realtime publish| Channel
  Channel -->|all app subscribers| API
```

The same backend process serves HTTP and STOMP, polls the outbox and consumes the Stream. The diagram groups those backend responsibilities; they are not distinct services.

### Frontend Component Architecture

```mermaid
flowchart TB
  Main[main.jsx: React root + BrowserRouter]
  App[App.jsx: routes]
  Auth[AuthProvider + protected/public routes]
  Chat[ChatPage: conversations, events, sync, dialogs]
  Pages[Login / Register / Discover / Requests views]
  Shell[AppShell + reusable UI states/components]
  Api[HTTP client + auth/user/conversation/message APIs]
  Realtime[STOMP client + event helpers]
  Main --> App --> Auth
  Auth --> Pages
  Auth --> Chat
  Chat --> Shell
  Chat --> Api
  Chat --> Realtime
  Pages --> Api
```

`ChatPage` orchestrates chat-related state, while APIs are small modules around the shared HTTP client. Views and presentational components are under `frontend/src/pages` and `components`.

### Backend Component Architecture

```mermaid
flowchart TB
  Client[Browser]
  subgraph Spring[Single Spring Boot process]
    Filter[JWT filter / STOMP interceptor]
    Controllers[REST controllers + STOMP controller]
    Services[Auth, conversation, membership, message, receipt, search, typing services]
    Repos[Spring Data repositories]
    Workers[OutboxPublisher + MessageDeliveryWorker]
    RedisAdapter[Redis realtime publisher/subscriber]
  end
  DB[(PostgreSQL)]
  Redis[(Redis)]
  Client --> Filter --> Controllers --> Services --> Repos --> DB
  Services -->|transactional outbox| DB
  Workers --> DB
  Workers --> Redis
  Redis --> RedisAdapter --> Client
```

Request authorization happens in the security filter/interceptor and domain services. JPA repositories handle durable reads/writes; the scheduled workers bridge persisted events to Redis.

### Complete Message Delivery Architecture

```mermaid
sequenceDiagram
  participant UI as React ChatPage
  participant API as MessageController/Service
  participant DB as PostgreSQL
  participant OP as OutboxPublisher
  participant S as Redis Stream
  participant W as MessageDeliveryWorker
  participant P as Redis Pub/Sub
  participant B as Backend subscriber + STOMP broker
  participant R as Recipient browser
  UI->>API: POST message with clientMessageId
  API->>DB: lock conversation; save message, receipts, outbox in transaction
  API-->>UI: 201 MessageResponse
  OP->>DB: claim pending outbox rows (SKIP LOCKED)
  OP->>S: append eventId/type/payloadJson
  W->>S: read as consumer group
  W->>P: publish per-recipient realtime event
  W->>DB: record processed event; acknowledge Stream record
  P-->>B: broadcast to every subscribed backend instance
  B-->>R: /user/queue/events over STOMP
  R->>API: later receipt acknowledgment / history sync
```

The recipient's live event is an acceleration path, while the stored message and sequence cursor provide recovery. Pub/Sub delivery itself is not durable.

### Database Architecture / ER Diagram

```mermaid
erDiagram
  USERS ||--o{ CONVERSATIONS : creates
  USERS ||--o{ CONVERSATION_MEMBERS : joins
  CONVERSATIONS ||--o{ CONVERSATION_MEMBERS : has
  CONVERSATIONS ||--o{ MESSAGES : contains
  USERS ||--o{ MESSAGES : sends
  MESSAGES ||--o{ MESSAGE_RECEIPTS : tracks
  USERS ||--o{ MESSAGE_RECEIPTS : acknowledges
  USERS ||--o{ CONNECTION_REQUESTS : participates
  MESSAGES ||--o{ OUTBOX_EVENTS : emits
  USERS { uuid id PK string username UK string email UK string password_hash }
  CONVERSATIONS { uuid id PK string type uuid created_by FK bigint next_message_sequence }
  CONVERSATION_MEMBERS { uuid id PK uuid conversation_id FK uuid user_id FK string role bigint last_read_sequence }
  MESSAGES { uuid id PK uuid conversation_id FK uuid sender_id FK string client_message_id bigint sequence_number }
  MESSAGE_RECEIPTS { uuid id PK uuid message_id FK uuid user_id FK timestamp delivered_at timestamp read_at }
  CONNECTION_REQUESTS { uuid id PK uuid user_low FK uuid user_high FK uuid requested_by FK string status }
  OUTBOX_EVENTS { uuid id PK string aggregate_type uuid aggregate_id string event_type string status }
  PROCESSED_EVENTS { uuid event_id PK timestamp processed_at }
```

The migration-defined relations are foreign keys for the user, conversation, membership, message, receipt, and connection-request rows. Outbox aggregate IDs are intentionally generic and are not declared as foreign keys. `processed_events.event_id` stores the event UUID used by the consumer for deduplication, but has no declared foreign key to the outbox table.

### Redis Messaging Architecture

```mermaid
flowchart LR
  DB[(Postgres outbox)] -->|poll/claim| Publisher[OutboxPublisher]
  Publisher -->|XADD| Stream[(sandesh:message-events)]
  Stream -->|consumer group sandesh-delivery| Worker[MessageDeliveryWorker]
  Worker -->|XACK after processing| Stream
  Worker -->|PUBLISH JSON| Topic[(sandesh:realtime)]
  Typing[TypingService] -->|PUBLISH transient event| Topic
  Topic --> SubA[RedisRealtimeSubscriber instance A]
  Topic --> SubB[RedisRealtimeSubscriber instance B]
  SubA --> StompA[Local STOMP user queue]
  SubB --> StompB[Local STOMP user queue]
```

Stream delivery uses a consumer group and explicit acknowledgment/recovery. Pub/Sub broadcasts to each backend process, which attempts local user-queue delivery. Typing skips the outbox/Stream and is therefore transient.

### Deployment Architecture

```mermaid
flowchart TB
  Browser[Developer browser]
  Vite[Vite dev server :5173\nREST and WS proxy]
  Backend[Spring Boot :8080\nrun separately]
  subgraph Compose[backend/docker-compose.yaml]
    Postgres[(PostgreSQL :5432)]
    Redis[(Redis :6379)]
    PgAdmin[pgAdmin :5050]
  end
  Browser --> Vite
  Vite -->|/api and /ws| Backend
  Backend --> Postgres
  Backend --> Redis
  PgAdmin --> Postgres
```

Compose does not include backend or frontend containers. `Vite` and Spring Boot are started separately in the local workflow; PostgreSQL and Redis are Compose dependencies.

### Complete Application Data Flow

```mermaid
flowchart LR
  Form[User action] --> Http[Authenticated REST request]
  Http --> Validate[DTO validation + JWT identity]
  Validate --> Service[Business rule service]
  Service --> Tx[PostgreSQL transaction]
  Tx --> Result[HTTP response]
  Tx --> Outbox[Outbox row]
  Outbox --> Stream[Redis Stream]
  Stream --> Consumer[Consumer group worker]
  Consumer --> Fanout[Redis Pub/Sub]
  Fanout --> Stomp[Per-user STOMP queue]
  Stomp --> State[React merge/update state]
  State --> Sync[Sequence-based REST reconciliation]
  Sync --> Tx
```

The request response confirms the synchronous database operation. The event pipeline refreshes other connected clients; later sync reconciles durable history.

## Part 5 — Project Structure and Navigation

```text
.
├── backend/
│   ├── pom.xml, mvnw, mvnw.cmd
│   ├── docker-compose.yaml, .env.example, pgadmin/
│   └── src/main/
│       ├── java/com/aadi/sandesh/
│       │   ├── SandeshApplication.java
│       │   ├── config/       # security, origins, Redis, WebSocket/STOMP
│       │   ├── controller/   # REST and STOMP entry points
│       │   ├── domain/       # JPA entities and enums
│       │   ├── dto/          # request/response/event records
│       │   ├── exception/    # API errors and domain exceptions
│       │   ├── messaging/    # outbox publisher and Redis bridge
│       │   ├── repository/   # JPA queries and lock methods
│       │   ├── security/     # JWT issue/parse and HTTP filter
│       │   └── service/      # business rules and scheduled worker
│       └── resources/
│           ├── application.yaml
│           └── db/migration/ # V1/V2 SQL schema evolution
├── frontend/
│   ├── package.json, vite.config.js, .env.example, README.md
│   └── src/
│       ├── api/, app/, auth/, routing/
│       ├── components/, pages/, styles/
│       ├── conversations/, messages/, realtime/, typing/, users/
└── doc/                     # this reference
```

### Important navigation map

| Area | Source files and call path |
|---|---|
| Startup/config | `backend/src/main/java/com/aadi/sandesh/SandeshApplication.java`, `backend/src/main/resources/application.yaml` |
| Authentication | `AuthController` → `AuthService` → `UserAccountRepository` and `JwtService`; `JwtAuthenticationFilter` populates request principal |
| REST entry points | `controller/AuthController.java`, `UserController.java`, `ConnectionRequestController.java`, `ConversationController.java`, `MessageController.java`, `MessageSearchController.java` |
| Message send | `MessageController` → `MessageService` → `MembershipService`, `RateLimitService`, repositories, outbox |
| Durable delivery | `messaging/OutboxPublisher.java` → `service/MessageDeliveryWorker.java` → Redis adapters |
| Conversation rules | `ConversationService.java`, `MembershipService.java`, `ConversationEventService.java` |
| WebSocket | `config/WebSocketConfig.java`, `WebSocketAuthInterceptor.java`; `controller/ChatWebSocketController.java` → `TypingService.java` |
| Database | `domain/*.java`, `repository/*.java`, `resources/db/migration/V1__initial_schema.sql`, `V2__usernames_and_connections.sql` |
| Frontend root/auth | `frontend/src/main.jsx`, `App.jsx`, `auth/AuthProvider.jsx`, `auth/authStorage.js`, `routing/` |
| Frontend chat | `pages/ChatPage.jsx`, `conversations/*`, `messages/*`, `realtime/*` |
| Frontend requests/discovery | `pages/DiscoverPage.jsx`, `RequestsPage.jsx`, `users/userApi.js` |
| HTTP contract | `frontend/src/api/httpClient.js`, `apiError.js`; Vite dev proxy in `frontend/vite.config.js` |

DTO request constraints are in `backend/src/main/java/com/aadi/sandesh/dto/**`; structured error conversion is `exception/GlobalExceptionHandler.java`. Repositories contain query details and database lock annotations. Most feature logic belongs in services rather than controllers.

## Part 6 — Backend Architecture Deep Dive

### Startup and dependency injection

`SandeshApplication.main` starts Spring Boot and enables scheduled work with `@EnableScheduling`. Component scanning creates controllers, services, repositories, security filters, WebSocket configuration, Redis listener container, and scheduled workers. Constructor injection is mostly generated with Lombok `@RequiredArgsConstructor`. The configured shutdown mode is graceful, with a 20-second phase timeout. JPA uses `open-in-view: false` and `ddl-auto: validate`; Flyway migrations establish schema and Hibernate checks entity compatibility.

### Request path and boundaries

1. Spring MVC receives JSON and maps it to a DTO.
2. `@Valid` invokes Jakarta Validation constraints.
3. `JwtAuthenticationFilter` validates a Bearer token and places the user UUID in the security context.
4. Controllers obtain that UUID using `@AuthenticationPrincipal` and call a service.
5. Service methods apply membership, role, connection, idempotency, and transaction rules.
6. Spring Data repositories issue SQL through JPA/Hibernate.
7. DTO responses prevent entity objects from being the wire contract.

`GlobalExceptionHandler` maps not found, unauthorized, forbidden, conflict, rate-limited, malformed, validation, and unexpected errors to `ApiError`. Generic errors are logged and returned without stack traces. Spring Security has separate JSON 401/403 handlers. Some exceptions thrown by STOMP handling follow the messaging channel rather than the REST error contract.

### Transactions and concurrent writes

Message sending is transactional. It first checks membership and the idempotency key, rate-limits new messages, loads recipient IDs, pessimistically locks the conversation row, allocates/increments `next_message_sequence`, and saves message, recipient receipt rows, and the outbox row. The transaction makes these durable changes commit or roll back together. A unique `(conversation_id, sequence_number)` is an additional database guard. The lock serializes sequence allocation for one conversation, but a hot group can become a contention point.

Connection request operations lock user rows in sorted ID order and lock the canonical pair row when present, while a unique pair constraint protects final consistency. Receipt transitions lock receipt rows and are monotonic. Outbox workers use PostgreSQL `FOR UPDATE SKIP LOCKED` so concurrent publishers can claim different ready rows.

### DTOs, validation, and errors

Key constraints include registration lengths/username pattern/email/password; message client ID/content bounds; conversation type/title/member count input bounds; and non-null receipt type. The service remains responsible for cross-field rules such as exact direct/group sizes, connected status, and role permissions. Validation errors include field/message pairs. Unknown exceptions become a generic 500 response.

## Part 7 — Frontend Architecture Deep Dive

`main.jsx` mounts React with browser routing. `App.jsx` composes `AuthProvider`, public-only login/register routes, and a protected chat application route. `AuthProvider` coordinates token/user state and listens for unauthorized responses. `authStorage.js` stores/restores browser auth state; inspect it before changing token persistence assumptions.

`ChatPage.jsx` is the main orchestration component. It loads conversations and request counts, tracks the active conversation and current messages, creates the STOMP client, merges incoming events, sends optimistic messages, performs history synchronization, and owns create/search/manage dialogs. API modules (`authApi`, `userApi`, `conversationApi`, `messageApi`, `searchApi`) call the shared `api/httpClient.js`.

The HTTP client attaches `Authorization: Bearer ...`, JSON headers/body, parses `ApiError`, and broadcasts a browser event on authenticated 401 responses. `apiError.js` maps common statuses to user-facing messages. `realtime/stompClient.js` authenticates the STOMP CONNECT frame, subscribes to `/user/queue/events`, reconnects with a 4-second initial delay (max 20 seconds), and invokes a reconnect callback after subsequent connects. `realtimeEvents.js` parses payload strings, merges by server ID or client ID, and sorts by sequence.

Optimistic messages are shown before the request finishes. A client-generated ID ties retry and server echo to one logical message. Failed bubbles offer retry with that same ID. On reconnect, the client refreshes conversations and synchronizes messages for the active chat. This improves recovery after a missed Pub/Sub/STOMP event; it does not turn WebSocket into a durable queue.

The frontend has reusable loading, empty, error, dialog, button, shell, and connection-status components. CSS is in `styles/globals.css`. No Redux/Zustand or test framework is declared; state is mainly local React state and refs.

## Part 8 — API Reference

All routes are under `/api`. Authentication routes are public; other REST routes require a valid Bearer JWT. UUID path variables and JSON bodies are validated where annotated.

| Method and path | Purpose / constraints |
|---|---|
| `POST /api/auth/register` | Create account; returns 201 and access token/profile. |
| `POST /api/auth/login` | Login with email or username in `email`, plus password. |
| `GET /api/users?q=` | Search directory; `q` defaults empty; max 50 results. |
| `POST /api/connections/requests` | Body `{ "userId": UUID }`; create or reciprocal-connect. |
| `GET /api/connections/requests/incoming` | List pending incoming requests. |
| `GET /api/connections/requests/outgoing` | List pending outgoing requests. |
| `POST /api/connections/requests/{requestId}/accept` | Recipient accepts. |
| `POST /api/connections/requests/{requestId}/reject` | Recipient rejects. |
| `DELETE /api/connections/requests/{requestId}` | Requester cancels. |
| `POST /api/conversations` | Create `DIRECT`/`GROUP` with title/member IDs; returns 201. |
| `GET /api/conversations` | Current user’s conversation list, latest preview and unread count. |
| `GET /api/conversations/{conversationId}` | Retrieve if member. |
| `POST /api/conversations/{conversationId}/members` | Manager adds user/role. |
| `DELETE /api/conversations/{conversationId}/members/{userId}` | Manager removes non-owner member. |
| `PATCH /api/conversations/{conversationId}` | Manager changes group title. |
| `DELETE /api/conversations/{conversationId}?permanent=false` | Leave for self; `permanent=true` only group owner. |
| `POST /api/conversations/{conversationId}/messages` | Send text with `clientMessageId`, content; returns 201. |
| `GET /api/conversations/{conversationId}/messages?afterSequence=0&size=50` | Initial latest page or incremental sync; size clamped to 1–100. |
| `POST /api/conversations/{conversationId}/messages/{messageId}/receipts` | Body `{ "type":"DELIVERED" }` or `READ`. |
| `GET /api/messages/search?q=...&size=50` | Search messages in currently visible member conversations; max 50. |

### WebSocket/STOMP contract

- Handshake endpoint: `/ws` by default (`sandesh.websocket.endpoint`).
- Client STOMP CONNECT header: `Authorization: Bearer <JWT>`.
- Server application prefix: `/app`; user prefix: `/user`; simple broker prefixes: `/queue`, `/topic`.
- Client sends typing to `/app/conversations/{conversationId}/typing` with `{ "typing": true|false }`.
- Client subscribes to `/user/queue/events` for realtime events.
- Redis Pub/Sub channel defaults to `sandesh:realtime`; event names are in `domain/enums/EventType.java`.

The backend does not expose a STOMP message-send destination; durable message send uses REST.

## Part 9 — Database Schema and Data Model

Migrations are `V1__initial_schema.sql` and `V2__usernames_and_connections.sql` in `backend/src/main/resources/db/migration`. IDs are UUIDs; timestamps are stored as SQL `TIMESTAMP` and Hibernate JDBC timezone is UTC.

| Table | Purpose and important constraints |
|---|---|
| `users` | UUID, display name, unique email, password hash, enabled, timestamps. V2 adds required username with case-insensitive unique index. |
| `conversations` | Type, optional title, creator FK, next sequence counter, timestamps. |
| `conversation_members` | Conversation/user FKs, role, last-read sequence, joined time, mute and hidden-after columns; unique conversation/user. User index. |
| `messages` | Conversation/sender FKs, client ID, sequence, type, content (4,000), time. Unique sender/client ID and conversation/sequence. Descending conversation/sequence index. |
| `message_receipts` | Message/user FKs, delivered/read timestamps; unique message/user; user/status index. |
| `outbox_events` | Generic aggregate/event, JSON text payload, status, attempts, retry availability, timestamps/error; ready-event index. |
| `processed_events` | Event UUID primary key and processed time, used for consumer deduplication. |
| `connection_requests` | Canonical pair, requester, status/timestamps; ordered-pair and requester checks, enumerated status check, unique pair, low/high status indexes. |

### Relationship and data-model notes

- A conversation has many memberships; membership stores per-user role and read cursor.
- A conversation has ordered messages; sequence numbers are allocated from the conversation row rather than derived from timestamps.
- A message has one receipt per recipient. The sender’s state is computed from active members’ receipts.
- Connection rows model a relationship/request state separately from chat membership.
- The outbox is generic and references an aggregate by type and UUID rather than a foreign key.
- `hidden_after_sequence` and `muted_until` exist in schema/entity, but no corresponding user-facing API behavior was verified in the inspected controllers/services.

Migrations are schema source of truth; entities map that schema. `ddl-auto: validate` is configured, not `create`/`update`.

## Part 10 — Redis, Events, and Background Processing

Redis is used in three distinct ways:

1. **Rate counter:** `rate:message:{userId}:{epochMinute}` is incremented atomically, with a two-minute expiry on first increment.
2. **Redis Stream:** `sandesh:message-events` stores outbox event IDs/types/payloads. Consumer group defaults to `sandesh-delivery`; consumer name defaults to host name or `local-worker`.
3. **Pub/Sub:** `sandesh:realtime` carries serialized realtime event envelopes to every backend subscriber. The configured channel may be overridden.

`OutboxPublisher` polls every 100 ms by default, takes up to 100 ready rows using `FOR UPDATE SKIP LOCKED`, appends them to the Stream, then marks published. Failed append increments attempts and schedules exponential retry (2 seconds upward, capped at 300 seconds); after 10 failures status becomes `FAILED`. There is no documented/manual dead-letter replay API.

`MessageDeliveryWorker` polls every 100 ms, creates the consumer group when the stream exists, reads batches (up to 100), processes known event types, publishes realtime events, records `processed_events`, then acknowledges. A recovery task every five seconds revisits this consumer’s pending records and claims other-consumer records idle at least 30 seconds. Malformed IDs/types and malformed/unknown payload types are acknowledged/dead-letter-counted; transient processing errors are left pending. Metrics counters are emitted when a `MeterRegistry` is available.

Consumer side effects are not atomic with writing the processed-event row and Redis Pub/Sub. The intended deduplication reduces repeats, but a crash between publish and durable mark can produce a duplicate event. Realtime consumers should therefore tolerate duplicates. Pub/Sub subscribers that are disconnected miss the fanout; the database-backed cursor sync is the recovery path.

Typing bypasses the outbox and Stream. `TypingService` membership-checks the sender, selects other members, and publishes start/stop events with `actorDisplayName` and `expiresInSeconds: 5`.

## Part 11 — Authentication and Security

- Registration hashes the password with `BCryptPasswordEncoder(12)`; plain passwords are not stored.
- `JwtService` creates signed HMAC JWTs with UUID subject, email claim, issue time, and expiration. TTL defaults to seven days.
- HTTP authentication is stateless. `JwtAuthenticationFilter` reads the Bearer header, verifies token signature/expiry, and sets UUID principal. Invalid tokens clear context; protected routes then return 401.
- STOMP CONNECT is separately authenticated by `WebSocketAuthInterceptor`, which reads the native Authorization header and sets the STOMP `Principal`.
- REST authorization is enforced by authenticated route policy and feature-level membership/role checks. The security configuration does not use method-role annotations; `MembershipService` is central to conversation access.
- CORS and WebSocket origins are an explicit allow-list from `SANDESH_ALLOWED_ORIGINS` (legacy fallback `SANDESH_WS_ALLOWED_ORIGINS`).
- CSRF is disabled alongside stateless bearer auth. Allowed headers include Authorization and Content-Type; credentials are enabled for CORS.
- `application.yaml` disables message/stacktrace inclusion in Spring's default web error pages. API errors do not include stack traces.

**Limitations observed:** no refresh token, token revocation list, password reset, email verification, or account management endpoint appears in the inspected source. The supplied `.env.example` values are placeholders; configure a strong secret and private credentials locally. Never expose backend secrets as `VITE_*` variables because Vite exposes those to browser code.

## Part 12 — Complete Feature Workflows

### Register and authenticate

1. React register/login form invokes `authApi` through shared HTTP client.
2. `AuthController` validates request DTO and invokes `AuthService`.
3. Register checks duplicates, BCrypt-encodes the password, saves `UserAccount`; login matches email or username and verifies enabled/password.
4. `JwtService` issues access JWT. Frontend stores auth state and route guards expose the protected chat UI.
5. Subsequent HTTP requests send Bearer JWT; STOMP CONNECT sends the same token as a native header.

### Discover and connect

1. Discover page searches `/api/users?q=...` and shows the current relationship state.
2. User sends request; backend canonicalizes pair and locks user rows in sorted order.
3. Recipient lists incoming and accepts/rejects. Requester may cancel.
4. A reciprocal request while pending automatically connects. Once connected, direct chat is permitted.

### Create/manage conversation

Creation validates unique membership IDs plus creator. Direct duplicates are found and returned; group creation creates owner/member rows, a system message and a per-member conversation-created outbox event. Add/remove/rename operations require owner/admin. Removing a member recalculates sender receipt aggregates and sends removal/update events. Regular delete removes only actor membership; permanent deletion requires group owner and deletes the conversation (cascades remove dependent rows according to migration constraints).

### Send, deliver, and read a message

1. Composer creates a client ID, inserts an optimistic item, and POSTs message.
2. Backend checks membership, handles duplicate key, applies rate limit, locks conversation, allocates sequence, and persists message/receipts/outbox atomically.
3. Outbox publisher places an event on the Stream. Consumer publishes one realtime event per recipient via Redis Pub/Sub.
4. Each backend subscriber routes events targeted to its local STOMP user queue. Recipient UI merges by server/client ID and sequence.
5. Frontend marks loaded incoming messages READ via receipt endpoint. Receipt state change persists and creates an outbox event to the sender. Receipt status advances monotonically.

### Reconnect and synchronize

STOMP reconnects automatically. After subsequent connect, `ChatPage` refreshes conversations and performs history sync using the last known sequence cursor. The REST sync endpoint clamps page size and returns ordered rows plus cursor/has-more. This handles a missed ephemeral realtime event as long as data is present in PostgreSQL and the user remains a member.

## Part 13 — Reliability, Errors, and Failure Scenarios

| Failure scenario | Actual behavior | Limitations |
|---|---|---|
| Invalid DTO/JSON/path UUID | 400 structured error from validation, malformed-body, or type-mismatch handlers. | Field detail only applies to bean validation. |
| Missing/expired HTTP JWT | Protected route returns JSON 401; frontend may dispatch unauthorized event and clear session. | No refresh/re-auth flow. |
| Forbidden conversation operation | Service membership/role checks throw 403. | Some business-rule violations are conflicts (409), by design. |
| PostgreSQL unavailable | DB-backed HTTP operations fail; generic handler may return 500. | No application-level DB circuit breaker or offline write queue verified. |
| Redis unavailable during outbox publish | Outbox row remains retryable with exponential backoff, eventually FAILED after 10 attempts. | Failed rows need operational inspection/replay; no admin endpoint verified. |
| Redis unavailable while consuming | Worker logs and retries later; Stream pending recovery handles unacked records. | Recovery depends on Redis availability and scheduled worker execution. |
| Pub/Sub subscriber or browser disconnected | Current event can be missed; STOMP reconnects and client syncs by sequence. | Pub/Sub itself has no replay; no push to offline clients. |
| Duplicate message HTTP retry | Same sender/client ID and same content/conversation returns stored result. | Reusing ID for changed body/conversation conflicts. |
| Duplicate Stream record | `processed_events` check then acknowledge; reduces duplicate handling. | Publish/mark transaction gap means duplicate realtime fanout remains possible. |
| Malformed/unknown Stream record | Worker acknowledges and counts/logs dead-letter; malformed payload does not block stream. | No separate dead-letter stream/replay interface found. |
| Receipt repeated/out of order | Monotonic transitions; repeated state change is no-op and emits no new event. | Receipt state is aggregated over current members, so membership changes affect displayed status. |
| Rate-limit Redis error | Process-local in-memory counter fallback is used. | Limit is no longer shared across instances; limits reset on restart. |
| Concurrent sends in one conversation | Pessimistic conversation lock serializes sequence allocation; unique constraint backs it. | Hot conversation throughput may be lock-bound. |

## Part 14 — Performance and Scalability

### Existing techniques

- Message history uses sequence-based slices and a composite `(conversation_id, sequence_number DESC)` index.
- User and connection lookups have indexes; usernames have a case-insensitive unique index.
- Conversation list queries batch latest previews, unread counts, and member responses for a list of conversation IDs.
- Initial/incremental history is bounded to 100 messages; search to 50; directory to 50.
- Hikari pool maximum defaults to 20 and minimum idle to 5; connection timeout is 3 seconds.
- Outbox publisher and Stream worker operate in batches of 100. Redis Stream consumer groups distribute records across workers; Pub/Sub broadcasts to app instances.
- Fixed-minute Redis rate limiting uses atomic increment and expiry.

### Growth behavior and constraints

As messages grow, PostgreSQL remains the system of record and sequence-indexed queries avoid loading an entire conversation at once. Search currently uses `lower(content) LIKE '%query%'`; without a matching trigram/full-text index, broad searches can become costly. The outbox table grows unless operational cleanup is added; processed-event records also have no retention cleanup in the inspected source. Conversation row locking serializes sends in the same conversation. Fanout writes one per-recipient outbox or event in several workflows, so very large groups increase writes. Redis Pub/Sub and the simple STOMP broker are not a durable, horizontally shared WebSocket session registry.

No throughput, latency, capacity, or benchmark data is present. Scaling recommendations (not current features): add full-text/trigram indexing, retention/archival policies, bounded/observable retry operations, external shared STOMP broker or managed realtime gateway, and consider partitioning/higher-throughput event infrastructure after measuring bottlenecks. Keep sequence ordering and idempotency guarantees explicit during any redesign.

## Part 15 — Testing and Quality Assurance

Repository inspection found no `backend/src/test` source files, frontend test/spec files, or test runner in `frontend/package.json`. The backend dependency list has no explicit test starter. Therefore no unit/integration/frontend test cases or coverage claims can be made from this checkout.

`frontend/README.md` lists `npm test` under validation, but `package.json` defines only `dev`, `build`, and `preview`; the documented test command is not wired in this repository. The README's `npm run build` command is present. Tests recommended for future work (not existing tests): idempotent/concurrent send and sequence assignment; authorization for nonmembers and roles; reciprocal connection races; outbox retry/reclaim/dedup windows; Redis-down rate limit behavior; receipt monotonicity/member removal; history cursor boundaries; STOMP auth/reconnect; and frontend optimistic/retry/sync merging.

No tests or build were run for this documentation task.

## Part 16 — Docker, Infrastructure, and Deployment

`backend/docker-compose.yaml` defines:

| Service | Image | Host port | Purpose |
|---|---|---:|---|
| `postgres` | `postgres:16-alpine` | 5432 | Persistent DB volume, health check via `pg_isready`. |
| `redis` | `redis:7-alpine` | 6379 | AOF enabled, persistent volume, `redis-cli ping` health check. |
| `pgadmin` | `dpage/pgadmin4:latest` | 5050 → 80 | DB UI, starts after healthy PostgreSQL; config references `./pgadmin/servers.json`. |

All use bridge network `sandesh-network`; named volumes are `postgres_data`, `redis_data`, `pgadmin_data`. `.env.example` provides placeholders for DB/pgAdmin credentials, Spring datasource/Redis, JWT secret, server port, pool values, token TTL, origins, WebSocket endpoint, rate limit and realtime channel. Compose interpolation requires the Compose variables to be supplied. Backend `application.yaml` optionally imports local `.env` as properties and reads Spring variables. No Dockerfile or Compose service for the Java or frontend application was found.

### Local development commands

Commands inferred directly from `frontend/README.md`, wrapper files and Compose configuration; not executed as part of this documentation task:

```powershell
# From backend; first configure backend/.env with real local credentials.
docker compose up -d postgres redis
.\mvnw spring-boot:run

# In a second terminal, from frontend.
npm install
npm run dev
```

Vite defaults proxy `/api` and `/ws` to localhost backend (HTTP `localhost:8080`, WS `/ws`); frontend page is normally on port 5173. If running the backend from another process/container, set the `VITE_*` targets and allowed backend origins consistently. PostgreSQL schema migrations are applied on backend startup through Flyway. Use `npm run build` to create the Vite production bundle; actual hosting/reverse proxy/TLS configuration is not supplied.

Production considerations are recommendations: use managed/secured DB and Redis, TLS, secret management, explicit origin allow-list, backups, metrics scraping, health probes, and a supported Java 25 runtime. These are not present as deployment manifests.

## Part 17 — Engineering Concepts Used in Sandesh

| Concept | Meaning and Sandesh use | Source / why it matters |
|---|---|---|
| Layered architecture / DI | Controllers accept requests; services enforce rules; repositories access storage; Spring supplies dependencies. | `controller/`, `service/`, `repository/`; keeps HTTP concerns from owning business rules. |
| REST | Resource routes use HTTP methods and JSON for durable operations. | Controllers and frontend API modules; easy request/response validation and history access. |
| JWT / password hashing | Signed token carries identity; BCrypt stores a one-way password hash. | `JwtService`, `JwtAuthenticationFilter`, `AuthService`; avoids storing plaintext passwords and server session state. |
| Relational normalization / constraints | Users, conversations, memberships, messages, receipts are separate linked rows with uniqueness/FKs. | V1/V2 migrations; avoids duplicating canonical relationship data and guards races. |
| ACID transaction | Message, receipts, and outbox are committed together. | `MessageService.send`; avoids a durable message with no corresponding event intent. |
| Pessimistic locking | Locks a conversation row while allocating sequence; locks request/receipt rows for state changes. | `ConversationRepository`, `MessageService`, connection/receipt services; prevents conflicting allocations/transitions. |
| Idempotency | Client ID uniquely identifies a sender's message retry. | `MessageService` and `uq` constraint; network retry does not create another message. |
| Transactional Outbox | Event intent is stored in same DB transaction as business change, then asynchronously published. | `OutboxEvent`, `OutboxPublisher`; avoids the DB-commit/Redis-publish dual-write gap. |
| Redis Streams consumer group | Retained internal work records, pending list, ack and idle claim. | `MessageDeliveryWorker`; allows retry/reassignment after worker failure. |
| Pub/Sub | Ephemeral broadcast from worker/typing service to backend instances. | Redis realtime adapters; simple fanout, but disconnected subscribers miss messages. |
| WebSocket/STOMP | Persistent connection with destinations and authenticated user queue. | WebSocket config/interceptor and STOMP client; lower-latency updates than polling. |
| Sequence cursor | Per-conversation monotonically allocated message number; clients request later rows. | `Conversation.nextMessageSequence`, `MessageQueryService`; supports ordering and catch-up. |
| Monotonic receipts | Read advances delivered and timestamps are not reverted. | `MessageReceipt`, `ReceiptService`; retries/out-of-order acknowledgments don't reduce state. |
| Fixed-window rate limit | Per-user per-minute atomic counter with TTL. | `RateLimitService`; bounds ordinary send bursts, with local fallback when Redis is down. |
| Optimistic UI | Show a pending message before server response and reconcile by client ID. | `ChatPage`, `realtimeEvents.js`; makes interaction feel responsive while network is pending. |

Concepts such as Kafka, end-to-end encryption, and distributed database sharding are not implemented and are not presented as current features.

## Part 18 — Architectural Decisions and Trade-offs

| Approach used | Why it fits the current implementation | Cost/limitation | Evidence type |
|---|---|---|---|
| PostgreSQL relational model | Referential relationships, uniqueness, transactional updates, row locks. | Relational scaling and write contention need measurement; text search is basic. | Evident in migrations/repositories; not a recorded decision log. |
| Spring modular monolith | One deployable backend with clear technical layers and shared transactions. | Scaling/deploying each domain independently is not possible without extraction. | Directly evident from one app/config/build. |
| REST + WebSocket | REST is simple for writes/history; STOMP carries low-latency updates/typing. | Two interaction paths and auth/reconnect logic to maintain. | Directly evident; rationale inferred from roles. |
| JWT access token | Stateless identity for HTTP and STOMP. | Revocation and long-term session management are limited. | Directly evident; historical motive not documented. |
| PostgreSQL outbox + Redis Stream | Database commit and event intent are atomic; stream supports ack/pending recovery. | More tables/workers and eventual consistency; Stream retention/cleanup and operational controls need attention. | Pattern evident; intent is explained in code comments. |
| Redis Pub/Sub for final fanout | Broadcasts events to all application instances so the local STOMP process can route a target user. | Ephemeral and duplicate delivery possible; missed events need DB sync. | Directly evident. |
| Per-conversation numeric sequence | Stable ordering/cursor independent of wall-clock precision. | Conversation row lock serializes sends in a busy chat. | Directly evident. |
| Client message ID | Repeated HTTP send can return same message. | Client must generate and preserve ID during retries; wrong reuse conflicts. | Directly evident. |
| Pessimistic database locks | Protects sequence, request pair, and receipt state against concurrent updates. | Locks increase contention/deadlock risk under load. | Directly evident in repository lock declarations. |

### General alternatives (not asserted as prior decisions)

| Concern | Current approach | Alternative | Trade-off |
|---|---|---|---|
| PostgreSQL vs MongoDB | PostgreSQL entities and FKs | MongoDB document store | Mongo may fit flexible event payloads; PostgreSQL better expresses current normalized constraints and row-level transactional coordination. |
| Redis vs Kafka | Redis Streams + Pub/Sub | Kafka | Kafka offers a larger retained log and ecosystem; adds infrastructure/operations and is not needed solely because an app has realtime events. |
| REST vs WebSocket | REST for durable operations, WebSocket for event delivery | All REST polling or all WebSocket commands | Polling is simpler but less timely; WebSocket-only adds command reliability, history, and validation complexity. |
| JWT vs sessions | Signed stateless access token | Server-side session cookie | Sessions make revocation simpler but require shared session state; JWT avoids session lookup but complicates revocation. |

At significantly larger scale, improvements should follow measurements: externalize STOMP broker/session routing, add search indexing, manage Stream/outbox/processed-event retention, define dead-letter replay and alerts, and revisit per-chat lock contention. These are future options, not current capabilities.

## Part 19 — End-to-End Application Lifecycle

1. User opens the Vite-hosted React app; `main.jsx` mounts router and auth provider.
2. Auth provider restores persisted auth state. Protected routes show login if no usable token exists.
3. User registers or logs in; backend validates input, stores/loads account, hashes/matches password, and returns JWT/profile.
4. Frontend attaches JWT to REST calls and to the STOMP CONNECT native Authorization header.
5. `ChatPage` requests conversation list and request counts. History is fetched for the active conversation.
6. STOMP connects to `/ws` and subscribes to `/user/queue/events`.
7. User submits a message; UI creates optimistic item and client ID.
8. Backend validates JWT/membership, checks duplicate ID, rate limit, locks conversation, assigns sequence, persists message/receipts/outbox transactionally.
9. HTTP response reconciles the optimistic item. A scheduled publisher moves outbox event to the Stream.
10. Consumer group worker processes the record, sends per-recipient envelope through Pub/Sub, records event ID, and acknowledges the Stream record.
11. Every app instance receives Pub/Sub; target instance sends the event through its STOMP user queue to a connected recipient.
12. UI merges the event; when a message is seen, UI posts a READ acknowledgment. Backend saves receipt and outbox event, eventually notifying sender.
13. On disconnect, client reports connection state and STOMP client retries. Offline messages remain in PostgreSQL.
14. On reconnect, frontend refreshes conversations and requests messages after its last sequence; this repairs missed realtime notifications for members.

```mermaid
sequenceDiagram
  actor User
  participant UI as React SPA
  participant API as Spring REST/Security
  participant DB as PostgreSQL
  participant WS as STOMP broker
  participant OP as Outbox/Stream worker
  participant Redis as Redis Pub/Sub
  participant Peer as Recipient SPA
  User->>UI: Open app and authenticate
  UI->>API: POST login/register
  API->>DB: verify/create account
  API-->>UI: JWT + profile
  UI->>WS: CONNECT with Bearer JWT
  WS-->>UI: CONNECTED; subscribe user queue
  UI->>API: GET conversations and initial message page
  API->>DB: read memberships/messages
  DB-->>API: rows and sequence cursor
  API-->>UI: conversation/history response
  User->>UI: Send text
  UI->>API: POST message + clientMessageId
  API->>DB: transaction: lock, sequence, message, receipts, outbox
  API-->>UI: 201 message response
  OP->>DB: claim ready outbox rows
  OP->>Redis: append Stream event
  OP->>Redis: consume, publish realtime envelope
  Redis-->>WS: broadcast to backend instances
  WS-->>Peer: targeted STOMP event
  Peer->>API: POST READ receipt
  API->>DB: update receipt and outbox
  Note over UI,Peer: Disconnects may miss Pub/Sub events
  UI->>WS: reconnect and resubscribe
  UI->>API: GET messages after last sequence
  API->>DB: read later messages
  DB-->>UI: catch-up page and next cursor
```

## Part 20 — Interview Preparation and Summary

### 2–3 minute project explanation

Sandesh is a full-stack messaging application with a React/Vite browser client and a Java/Spring Boot backend. Users register with a username and email, discover one another, send connection requests, then create direct or group conversations. PostgreSQL stores users, memberships, messages, sequence numbers, receipts, and an event outbox. REST handles account, conversation, message, receipt, search, and history operations. WebSocket/STOMP is used for typing and realtime event delivery.

For a message send, the backend checks membership and an idempotency key, rate-limits the sender, locks the conversation to allocate an ordered sequence, and commits the message, recipient receipt rows, and outbox event in one PostgreSQL transaction. A scheduled publisher transfers committed events to a Redis Stream. A consumer group processes them and uses Redis Pub/Sub to fan the events to backend instances, which route them to connected users through STOMP. If a client is offline or misses the ephemeral event, it reconnects and synchronizes from PostgreSQL using its last message sequence. The current system is a modular monolith with external PostgreSQL and Redis dependencies. It has no verified automated test suite in this checkout, and its production deployment topology is not included.

### Strong implementation points and challenges

- Atomic outbox intent avoids committing a message without recording the need to publish an event.
- Client-generated IDs make ordinary retry idempotent.
- Conversation sequence plus row lock provides deterministic per-conversation message ordering.
- Consumer groups, pending recovery, and processed-event IDs improve worker recovery and reduce repeats.
- REST synchronization complements transient realtime delivery.
- Membership/role checks are enforced at service boundaries.

These are features of the code; no repository history or interview account of the original design motivation was available. Describe their behavior, not an unsupported claim that they solve every failure mode.

### Project-specific questions and answers

1. **Why use both REST and WebSocket?** REST handles durable commands and paginated reads; STOMP delivers events and typing updates promptly.
2. **Why PostgreSQL rather than MongoDB?** The current data has strong relations and uniqueness rules, and message/outbox writes need one relational transaction. This is implementation fit, not a documented historical decision.
3. **What does Redis do?** Atomic rate counters, a Stream for internal delivery work, and Pub/Sub fanout to backend instances.
4. **Why use both Stream and Pub/Sub?** Stream supports retention, consumer groups, pending records and acknowledgment; Pub/Sub is a simpler broadcast to all live subscribers.
5. **What is the outbox pattern here?** Business data and an event row are saved in one DB transaction; a scheduled publisher sends the event later.
6. **How is message order maintained?** Each conversation has a next-sequence value; the backend locks that conversation row before incrementing and saving.
7. **How are duplicate HTTP sends handled?** `(senderId, clientMessageId)` is unique. Same ID/content/conversation returns the existing response; changed content conflicts.
8. **How are concurrent sends handled?** Pessimistic lock serializes sequence allocation per conversation, with a unique sequence constraint as a second guard.
9. **What if Redis is unavailable during event publishing?** Outbox remains pending and retries with exponential backoff; after ten failures it is marked FAILED.
10. **What if Redis is unavailable for rate limiting?** A local in-memory fixed-window fallback is used, which is not shared across instances.
11. **What happens to messages for offline recipients?** They remain in PostgreSQL. The recipient's later history sync retrieves them; no push notification is implemented.
12. **How does a client recover missed realtime messages?** STOMP reconnect callback triggers a sequence-based REST sync.
13. **How is WebSocket authentication done?** The client sends Bearer JWT in the STOMP CONNECT native Authorization header; interceptor validates it and sets the principal.
14. **Where is conversation membership enforced?** `MembershipService` is called from message/history/receipt/typing and conversation service operations; manager checks require OWNER or ADMIN.
15. **Who can create direct chats?** Only users with a connected relationship; a duplicate direct chat is reused.
16. **How do connection requests avoid duplicate pairs?** The service orders UUID pairs, locks users in a stable order, and the database enforces pair uniqueness.
17. **What do receipts mean?** Each recipient has delivered/read timestamps; sender state is aggregate over currently active conversation members.
18. **Does READ imply DELIVERED?** Yes. `MessageReceipt.markRead` marks delivery first and timestamps are monotonic.
19. **How does unread count work?** Incoming text messages whose sequence exceeds the member's last-read sequence are counted; system messages are excluded.
20. **How does message search work?** PostgreSQL case-insensitive substring `LIKE` over messages joined to current conversation membership; max 50 results.
21. **What happens to malformed Stream events?** Invalid event identifiers/types or payloads are logged/counted and acknowledged so a poison record does not block later events.
22. **Is realtime exactly-once?** No. Processed IDs reduce duplicates, but Pub/Sub side effects and processed-event persistence are not atomic; UI reconciliation should tolerate repeats.
23. **Is the backend microservices-based?** No. It is one Spring Boot process with internal modules, plus separate PostgreSQL and Redis processes and a browser app.
24. **What are the main current limits?** No automated tests found; Pub/Sub is ephemeral; local rate-limit fallback diverges across instances; substring search may be expensive; no attachments, account recovery, or production deployment manifests.
25. **What would you improve first at larger scale?** Add tests and operational visibility/replay, measure query/lock behavior, index search, define event retention, then consider shared realtime infrastructure based on measured needs.
26. **Does the frontend README's `npm test` work?** The package scripts do not define `test`; README and package metadata disagree.

### Discrepancies and verification limits

- `frontend/README.md` documents `npm test`, but no `test` script or test files were found.
- `frontend/README.md` describes local frontend defaults and build steps; no backend root README or deployment manifest was found.
- Older documentation artifacts under `docs/` appeared deleted in the existing working tree during inspection. They were not restored, edited, or treated as source truth.
- `conversation_members.hidden_after_sequence` and `muted_until` exist in the migration/entity, but active API behavior for them was not found.
- Add-member role assignment is not restricted to `MEMBER` in the service; the UI sends `MEMBER`, while the API accepts a requested enum role from a manager.
- No automated tests, coverage, load results, production topology, or monitoring scrape setup could be verified.
- The `pgadmin` service mounts `./pgadmin/servers.json`; the source file inventory did not show that JSON file, so pgAdmin's preloaded server configuration could not be verified.

