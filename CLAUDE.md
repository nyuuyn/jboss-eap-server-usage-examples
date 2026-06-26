# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Intent

This is a Maven multi-module Java project demonstrating WildFly application deployment. The server is provisioned entirely by Maven at build time via the WildFly Maven Plugin and Galleon — no pre-installed server is required.

## Module Layout

| Module | Artifact suffix | Role |
|---|---|---|
| `war/` | `-war` | JAX-RS application code; produces the WAR |
| `ear/` | `-ear` | Packages the WAR into an EAR via `maven-ear-plugin` |
| `server/` | `-server` | Provisions WildFly via Galleon and deploys the EAR; owns `wildfly-maven-plugin` |

## Build Commands

```powershell
# Full build + install all modules (required before first wildfly:run)
mvn install -DskipTests

# Re-provision server and start with the deployed EAR
mvn wildfly:run -pl server

# Graceful shutdown
mvn wildfly:shutdown -pl server

# Run a single test class
mvn verify -pl war -Dtest=MyTestClass

# Start the provisioned server directly (after mvn install)
server\target\server\bin\standalone.bat          # Windows
server/target/server/bin/standalone.sh           # Linux/macOS
```

`mvn wildfly:run -pl server` re-runs the `package` phase for the server module only (provisioning is skipped if `server/target/server` already exists). After changing WAR or EAR sources, run `mvn install -DskipTests` first so the updated EAR reaches the local Maven repository before the server module copies it.

## Architecture

- **`wildfly-maven-plugin`** lives only in `server/pom.xml`. It provisions a trimmed WildFly server into `server/target/server`, then copies the EAR into `standalone/deployments/`.
- **Galleon feature packs** are declared in `server/pom.xml` under `<feature-packs>`. The feature pack used is `org.wildfly:wildfly-galleon-pack` from Maven Central — no Red Hat subscription required.
- **Galleon layers** — `jaxrs`, `cdi`, `management`. The `management` layer is required by `wildfly:run` to detect server startup via the management HTTP API on `:9990`.
- **EAR → server handoff** — `server/pom.xml` uses `maven-dependency-plugin:copy` (bound to `process-resources`) to pull the EAR from the local Maven repository into `server/target/` before `wildfly:package` runs.
- The provisioned server lives at `server/target/server` and is regenerated when that directory is deleted. It is not committed to source control.

## Key Versions

| Component | Version |
|---|---|
| WildFly | 27.0.1.Final |
| Jakarta EE | 10 (`jakarta.*` namespace) |
| Java baseline | 11 |
| wildfly-maven-plugin | 4.x |
