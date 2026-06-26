# arc42 Architecture Documentation

**WildFly Server Usage Examples**
Version 1.0 · WildFly 27.0.1.Final · Jakarta EE 10

---

## Table of Contents

1. [Introduction and Goals](#1-introduction-and-goals)
2. [Constraints](#2-constraints)
3. [Context and Scope](#3-context-and-scope)
4. [Solution Strategy](#4-solution-strategy)
5. [Building Block View](#5-building-block-view)
6. [Runtime View](#6-runtime-view)
7. [Deployment View](#7-deployment-view)
8. [Crosscutting Concepts](#8-crosscutting-concepts)
9. [Architecture Decisions](#9-architecture-decisions)
10. [Quality Requirements](#10-quality-requirements)
11. [Risks and Technical Debt](#11-risks-and-technical-debt)
12. [Glossary](#12-glossary)

---

## 1. Introduction and Goals

### Purpose

This project is a reference example demonstrating how to provision, configure, and deploy to a WildFly application server entirely through Maven — without requiring a pre-installed server. It is intended as a starting point or learning resource for teams adopting WildFly 27 / Jakarta EE 10.

### Functional Requirements

| ID | Requirement |
|----|-------------|
| F-1 | A JAX-RS endpoint is reachable at `GET /api/hello` and returns a JSON greeting. |
| F-2 | The greeting target word is configured server-side via a WildFly naming subsystem binding, not hardcoded in application code. |

### Quality Goals

| Priority | Quality Goal | Motivation |
|----------|-------------|------------|
| 1 | **Reproducibility** | Any developer can run `mvn install -DskipTests && mvn wildfly:run -pl server` on a clean checkout and get a running server with no manual steps. |
| 2 | **Demonstrability** | Each concern (application code, configuration, packaging, server) lives in its own Maven module so the separation is immediately visible. |
| 3 | **Minimalism** | The provisioned WildFly server includes only the Galleon layers the application actually needs, keeping the footprint small. |

### Stakeholders

| Role | Interest |
|------|---------|
| Developer adopting WildFly | Wants a concrete, runnable example of Galleon-based provisioning and CLI server configuration. |
| DevOps / Build engineer | Wants to understand how to produce a self-contained, deployable server image from a Maven build. |

---

## 2. Constraints

### Technical Constraints

| Constraint | Reason |
|-----------|--------|
| Java 11 (minimum) | Required by WildFly 27. |
| Maven 3.8+ | Multi-module reactor and dependency resolution. |
| WildFly 27.0.1.Final | Pinned version; Galleon feature-pack schema version must match the wildfly-maven-plugin version. Plugin 4.x is incompatible with WildFly 32+ (Galleon schema 3.0). |
| Jakarta EE 10 (`jakarta.*` namespace) | WildFly 27 is the first WildFly release certified for Jakarta EE 10. Application code must use `jakarta.*`, not `javax.*`. |
| Internet access during first build | Galleon downloads the WildFly feature pack (~200 MB) from Maven Central on first provisioning. Subsequent builds reuse `server/target/server`. |

### Organisational Constraints

| Constraint | Reason |
|-----------|--------|
| No pre-installed server | The server must be fully reproducible from source. No out-of-band installation steps are permitted. |

---

## 3. Context and Scope

### System Context

```
┌─────────────────────────────────────────────────────────────┐
│                       Developer machine                      │
│                                                             │
│   ┌──────────┐   mvn install   ┌──────────────────────────┐│
│   │  Maven   │────────────────▶│  WildFly (target/server) ││
│   │  Build   │                 │  port 8080 (HTTP app)    ││
│   └──────────┘                 │  port 9990 (management)  ││
│                                └──────────────────────────┘│
│                                           ▲                 │
│   ┌──────────┐    GET /api/hello          │                 │
│   │  Client  │───────────────────────────▶│                 │
│   │ (curl /  │◀───────────────────────────│                 │
│   │ browser) │  {"message":"Hello, world"}│                 │
│   └──────────┘                            │                 │
└─────────────────────────────────────────────────────────────┘
```

There are no external systems. All components (server, application, configuration) are produced by the Maven build from this repository.

### Build-time vs. Runtime Boundary

The Maven build is responsible for everything that happens before the server starts:
- Compiling and packaging the WAR
- Wrapping the WAR in an EAR
- Provisioning the WildFly runtime via Galleon
- Applying server configuration via CLI scripts (naming bindings, subsystem changes)
- Copying the EAR into the provisioned server's deployment directory

At runtime the server reads its own generated `standalone.xml` and serves the already-deployed EAR.

---

## 4. Solution Strategy

| Decision | Choice | Rationale |
|----------|--------|-----------|
| Server provisioning | WildFly Maven Plugin + Galleon | No pre-installed server needed; layered composition keeps the runtime small; version is declared in `pom.xml` and reproducible. |
| Module structure | Maven multi-module (5 modules) | Each concern is isolated: application code, CLI configuration, EAR assembly, and server wiring can evolve independently. |
| Server configuration | WildFly CLI scripts (`configure-server.cli`) | CLI scripts are the idiomatic WildFly way to modify subsystem configuration; they run against an embedded server during provisioning and produce a configured `standalone.xml`. |
| Configuration injection | JNDI naming subsystem binding + `@Resource` | Decouples the configured value from application code; demonstrates a realistic pattern for passing environment-specific values to a deployed application. |
| Deployment format | EAR wrapping a WAR | Demonstrates enterprise deployment conventions; the EAR `application.xml` explicitly controls the web context root. |

---

## 5. Building Block View

### Level 1 — Maven Reactor

```
jboss-eap-server-usage-examples   (parent pom)
├── war     ──▶  application WAR
├── cli     ──▶  CLI configuration JAR
├── ear     ──▶  enterprise archive (WAR inside EAR)
└── server  ──▶  provisioned WildFly server + deployment
```

**Build order** (resolved by Maven from declared dependencies):
`parent` → `war` → `cli` → `ear` → `server`

### Level 2 — Module Details

#### `war` — Application Module

| Artifact | Role |
|----------|------|
| `JaxRsActivator` | Registers the JAX-RS application at `/api`. |
| `HelloResource` | `GET /hello` endpoint; injects `java:global/greeting` via `@Resource` and returns a JSON greeting. |
| `WEB-INF/beans.xml` | Activates CDI with `bean-discovery-mode="annotated"`. |

The module has no dependency on WildFly-specific APIs; the only compile-time dependency is `jakarta.platform:jakarta.jakartaee-api:10.0.0` (scope `provided`).

#### `cli` — Server Configuration Module

| Artifact | Role |
|----------|------|
| `configure-server.cli` | WildFly CLI script. Adds a simple String binding (`value=world`) to `java:global/greeting` in the naming subsystem. |

The module produces a JAR with the CLI file at its root. The `server` module unpacks this JAR to obtain the script path before provisioning.

#### `ear` — Assembly Module

Wraps the WAR inside an EAR using `maven-ear-plugin`. Generates `application.xml` that pins the web context root to `/jboss-eap-server-usage-examples`. Produces `jboss-eap-server-usage-examples.ear`.

#### `server` — Server Module

Orchestrates three sequential steps within the Maven `package` phase:

1. `maven-dependency-plugin:copy` → copies the EAR from the local repository to `target/`.
2. `maven-dependency-plugin:unpack` → unpacks the CLI JAR to `target/scripts/`.
3. `wildfly-maven-plugin:package` →
   a. Galleon provisions a trimmed WildFly into `target/server`.
   b. `<packaging-scripts>` runs `configure-server.cli` against an embedded server, writing the naming binding into `standalone.xml`.
   c. Copies the EAR to `target/server/standalone/deployments/`.

---

## 6. Runtime View

### Application Startup

```
Developer
    │
    ├─ mvn install -DskipTests          (builds all modules, provisions server/target/server)
    │
    └─ mvn wildfly:run -pl server
            │
            ├─ wildfly:package skipped  (server/target/server already exists)
            ├─ Starts standalone.bat / standalone.sh
            ├─ Undertow binds on 127.0.0.1:8080
            ├─ Management interface binds on 127.0.0.1:9990
            ├─ EAR deployed (deployment scanner picks up standalone/deployments/*.ear)
            ├─ Plugin connects to :9990, detects STARTED state
            └─ Server is ready
```

### Request Handling — `GET /api/hello`

```
HTTP Client
    │
    │  GET http://127.0.0.1:8080/jboss-eap-server-usage-examples/api/hello
    ▼
Undertow (HTTP listener :8080)
    │
    ▼
RESTEasy (JAX-RS runtime)
    │  matches path /api/hello → HelloResource#hello()
    ▼
HelloResource
    │  @Resource field `greeting` already injected at deploy time
    │  from java:global/greeting (JNDI naming subsystem)
    │  value: "world"
    ▼
Response builder
    │
    └─▶  HTTP 200  {"message":"Hello, world!"}
```

The `@Resource(lookup = "java:global/greeting")` field is resolved once during deployment, not per-request. The JNDI binding is set in `standalone.xml` by the CLI script and available to all deployments on the server.

### Server Shutdown

```
Developer
    │
    └─ mvn wildfly:shutdown -pl server
            │
            └─ Connects to :9990, sends shutdown operation
                    │
                    └─ WildFly undeploys EAR, stops all services, exits
```

---

## 7. Deployment View

### Build Output

After `mvn install -DskipTests`, the relevant artifacts are:

```
server/target/
├── jboss-eap-server-usage-examples.ear        ← copy of the EAR (input to Galleon step)
├── scripts/
│   └── configure-server.cli                   ← unpacked from cli JAR
└── server/                                    ← self-contained WildFly installation
    ├── bin/
    │   ├── standalone.bat
    │   └── standalone.sh
    ├── standalone/
    │   ├── configuration/
    │   │   └── standalone.xml                 ← modified by configure-server.cli
    │   └── deployments/
    │       └── jboss-eap-server-usage-examples.ear
    └── modules/                               ← only layers: jaxrs, cdi, management
```

`server/target/server` is a fully self-contained WildFly installation. It can be started directly without Maven:

```
server\target\server\bin\standalone.bat   (Windows)
server/target/server/bin/standalone.sh   (Linux / macOS)
```

### Galleon Layers

| Layer | Purpose |
|-------|---------|
| `jaxrs` | Undertow HTTP listener, RESTEasy JAX-RS runtime, base EE layer. |
| `cdi` | Weld CDI container. |
| `management` | Management HTTP interface on `:9990`. Required by `wildfly:run` to detect server startup. |

All other WildFly subsystems (EJB, JPA, JMS, etc.) are excluded. This reduces the provisioned server from ~250 MB to roughly 80 MB.

### Naming Subsystem Binding (from `configure-server.cli`)

```xml
<!-- written into standalone.xml during wildfly:package -->
<subsystem xmlns="urn:jboss:domain:naming:2.0">
    <bindings>
        <simple name="java:global/greeting" value="world" type="java.lang.String"/>
    </bindings>
    ...
</subsystem>
```

---

## 8. Crosscutting Concepts

### Jakarta EE 10

The application uses `jakarta.*` APIs throughout. The only compile-scope dependency is the Jakarta EE 10 platform API umbrella (`jakarta.platform:jakarta.jakartaee-api:10.0.0`), declared once in the parent `dependencyManagement` block. All implementations are provided by WildFly at runtime.

### CDI as Integration Glue

`HelloResource` carries `@RequestScoped`, making it a CDI-managed bean. This enables `@Resource` injection to be processed by the container. The `beans.xml` with `bean-discovery-mode="annotated"` restricts scanning to annotated beans only, avoiding accidental discovery.

### Configuration Externalisation via JNDI

Application code never hardcodes configuration values. The string `"world"` lives exclusively in `configure-server.cli`. Changing the configured value requires only:
1. Editing `configure-server.cli`.
2. Re-provisioning: `mvn clean install -DskipTests -pl server`.

This pattern scales to real values such as database URLs or API endpoint addresses.

### Build Reproducibility

`server/target/server` is regenerated from scratch whenever the directory is absent. Committed source + `mvn install` is the only prerequisite. No manual setup, no installation guide, no shared environment assumptions.

---

## 9. Architecture Decisions

### ADR-001: One Maven Module per Concern

**Context:** The project needs to demonstrate multiple distinct capabilities: application logic, CLI-based configuration, EAR packaging, and server provisioning.

**Decision:** Each capability is isolated in its own Maven module. The server module depends on the ear and cli modules, making the dataflow explicit in `pom.xml`.

**Consequences:** Adding further examples (e.g., a JPA module) means adding a new sibling module without touching existing ones. The tradeoff is that `mvn install` must precede `mvn wildfly:run -pl server` because the server module resolves the cli and ear artifacts from the local Maven repository.

---

### ADR-002: CLI Scripts as a Packaged Maven Artifact

**Context:** CLI scripts could live directly inside `server/src/` or be inlined as `<commands>` in `server/pom.xml`.

**Decision:** CLI scripts are a resource in the `cli` module, packaged as a JAR. The `server` module unpacks this JAR to obtain the scripts at build time.

**Consequences:** The cli module can be versioned, tested, and reused independently. It can also be replaced with an alternative configuration module (e.g., a Helm chart overlay or an Ansible playbook) without touching the application modules.

---

### ADR-003: Galleon Layers Instead of Full Server Provisioning

**Context:** WildFly can be provisioned as a full installation (~250 MB) or as a trimmed installation via Galleon layers.

**Decision:** Only the layers required by the application (`jaxrs`, `cdi`, `management`) are declared.

**Consequences:** Smaller binary (~80 MB), faster startup, reduced attack surface. The tradeoff is that adding features (JPA, JMS) requires explicitly adding the corresponding Galleon layer.

---

### ADR-004: JNDI Naming Binding over System Properties

**Context:** The greeting target value could be passed as a JVM system property (`-Dgreeting.target=world`) or as a JNDI binding in the naming subsystem.

**Decision:** The naming subsystem binding is used.

**Consequences:** The pattern is more representative of real-world WildFly configuration (datasources, connection factories). It demonstrates the full CLI → `standalone.xml` → `@Resource` injection chain. System properties would be simpler but less instructive.

---

### ADR-005: WildFly (Community) over JBoss EAP (Supported)

**Context:** WildFly and JBoss EAP share the same codebase. EAP is the Red Hat-supported, subscription-gated product; WildFly is the community upstream released freely on Maven Central.

**Decision:** This project uses the community WildFly distribution (`org.wildfly:wildfly-galleon-pack`).

**Consequences:**

No Red Hat subscription is required to build or run the project, lowering the barrier for contributors. The tradeoff is that WildFly does not carry Red Hat's production support SLA.

Switching to JBoss EAP requires the following changes across the project. All changes are mechanical; no architectural decisions change.

| Layer | File | Change |
|-------|------|--------|
| Version | `pom.xml` | `version.wildfly` → EAP version string (e.g. `7.4.0.GA-redhat-00009`); `version.wildfly.maven.plugin` → `3.0.2.Final` |
| Repository | `pom.xml` | Add Red Hat GA repository (`https://maven.repository.redhat.com/ga/`) to `<repositories>` and `<pluginRepositories>` |
| Credentials | `~/.m2/settings.xml` | Add `<server id="redhat-ga">` with Red Hat subscription username/password |
| Feature pack | `server/pom.xml` | `org.wildfly:wildfly-galleon-pack` → `org.jboss.eap:wildfly-ee-galleon-pack` |
| API dependency | `pom.xml` | `jakarta.platform:jakarta.jakartaee-api:10.0.0` → `javax:javaee-api:8.0` |
| Java imports | `war/**/*.java` | All `jakarta.*` → `javax.*` (JAX-RS, CDI, `@Resource`) |
| CDI descriptor | `war/.../beans.xml` | Namespace `https://jakarta.ee/xml/ns/jakartaee` → `http://xmlns.jcp.org/xml/ns/javaee`; `version="4.0"` → `version="2.0"` |

The plugin version change is mandatory: `wildfly-maven-plugin:4.x` is incompatible with the EAP 7.4 Galleon feature-pack schema. `3.0.2.Final` is the appropriate version for EAP 7.4.

See the **Switching to JBoss EAP** section in `README.md` for the exact XML snippets.

---

## 10. Quality Requirements

### Quality Scenarios

| ID | Quality Attribute | Scenario | Measure |
|----|-------------------|----------|---------|
| Q-1 | Reproducibility | A developer clones the repository on a machine with only Java 11 and Maven 3.8 installed. | `mvn install -DskipTests && mvn wildfly:run -pl server` completes without errors and the endpoint responds with HTTP 200. |
| Q-2 | Build speed (incremental) | A developer changes `HelloResource.java` and restarts the server. | `mvn install -DskipTests -pl war && mvn clean install -DskipTests -pl server && mvn wildfly:run -pl server` completes in under 60 seconds on a laptop with internet access (no re-provisioning). |
| Q-3 | Observability | The running server exposes a management API. | `mvn wildfly:shutdown -pl server` completes without error, confirming `:9990` is reachable. |

---

## 11. Risks and Technical Debt

| ID | Risk / Debt | Impact | Mitigation |
|----|------------|--------|------------|
| R-1 | **Plugin/server version coupling.** `wildfly-maven-plugin:4.x` is incompatible with WildFly 32+ (Galleon feature-pack schema 3.0). Upgrading WildFly requires a matching plugin upgrade. | Medium — breaks the build on upgrade. | Pin both versions in a single property block in the parent `pom.xml`. Document the coupling in CLAUDE.md. |
| R-2 | **No automated tests.** The project has no unit or integration tests. | Low for an example project; high if used as a production template. | Add Arquillian or REST-assured integration tests as a next step. |
| R-3 | **`mvn wildfly:run` leaves a dangling process.** If the Maven process is killed (e.g., timeout), the WildFly JVM continues running on `:8080` and `:9990`. Subsequent `wildfly:run` invocations fail with "server already running". | Low — developer inconvenience only. | Always use `mvn wildfly:shutdown -pl server` or `Ctrl+C` to stop. Kill orphaned Java processes with `Get-Process java \| Stop-Process` (Windows). |
| R-4 | **`server/target/server` is not cleaned automatically.** The `wildfly:package` goal skips provisioning if the directory exists, meaning CLI script changes are not picked up without an explicit `mvn clean -pl server`. | Low — but surprising to new contributors. | Documented in CLAUDE.md. Consider adding a Maven Enforcer rule or a lifecycle binding that cleans on CLI JAR changes. |

---

## 12. Glossary

| Term | Definition |
|------|-----------|
| **Galleon** | A provisioning tool for WildFly that assembles a server from a set of feature packs and layers. Only the declared layers and their dependencies are installed, producing a trimmed server. |
| **Feature pack** | A Galleon artifact that describes a set of WildFly subsystems, their configuration templates, and required modules. For this project: `org.wildfly:wildfly-galleon-pack:27.0.1.Final`. |
| **Layer** | A named unit within a feature pack representing a coherent set of capabilities (e.g., `jaxrs`, `cdi`). Layers declare dependencies on other layers. |
| **EAR** | Enterprise Archive. A zip file (`.ear`) that bundles one or more WARs, EJB JARs, and a deployment descriptor (`application.xml`). The canonical deployment unit for Jakarta EE applications. |
| **WAR** | Web Application Archive. A zip file (`.war`) containing a web application's classes, static resources, and deployment descriptors. |
| **WildFly CLI** | WildFly's Command Line Interface for server management. CLI scripts (`.cli`) can add, remove, or modify subsystem resources in `standalone.xml`. In this project, scripts are applied against an embedded server during the Maven build (`packaging-scripts`). |
| **Naming subsystem** | A WildFly subsystem (`urn:jboss:domain:naming`) that manages the server's JNDI namespace. Supports `simple` bindings (plain values), `object-factory` bindings, and lookups from external JNDI trees. |
| **JNDI** | Java Naming and Directory Interface. The standard Java API for looking up named resources. WildFly exposes resources under `java:global/`, `java:app/`, `java:module/`, and `java:comp/` namespaces. |
| **`@Resource`** | Jakarta EE annotation that triggers container-managed injection of a named resource from the JNDI namespace at component creation time. |
| **`wildfly:package`** | A goal of `wildfly-maven-plugin` that provisions a WildFly server with Galleon, applies CLI scripts, and copies the project's deployment artifact into the server's `deployments/` directory. |
| **`wildfly:run`** | A goal of `wildfly-maven-plugin` that starts the provisioned server, deploys the application via the management API, and keeps the process alive (analogous to `mvn spring-boot:run`). |
| **`packaging-scripts`** | A `wildfly-maven-plugin` configuration element that references CLI scripts to be executed against an embedded server during the `wildfly:package` goal, before the server is fully started. |