# WildFly Server Usage Examples

A Maven multi-module project demonstrating how to provision, configure, and deploy to a [WildFly 27](https://www.wildfly.org/) application server entirely through Maven — no pre-installed server required.

[![Build](https://github.com/nyuuyn/jboss-eap-server-usage-examples/actions/workflows/build.yml/badge.svg)](https://github.com/nyuuyn/jboss-eap-server-usage-examples/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

## What this demonstrates

- **Galleon provisioning** — WildFly is assembled from feature-pack layers during `mvn install`; only the layers the application needs are installed.
- **CLI-based server configuration** — a naming subsystem binding is applied via a WildFly CLI script during provisioning and written into `standalone.xml`.
- **EAR packaging** — the WAR is wrapped in an EAR with an explicit context root.
- **Multi-module separation** — application code, server configuration, EAR assembly, and server wiring each live in their own Maven module.

## Prerequisites

| Tool | Minimum version |
|------|----------------|
| Java | 11 |
| Maven | 3.8 |

Internet access is required on the first build to download the WildFly Galleon feature pack (~200 MB). Subsequent builds reuse the Maven local repository cache.

## Quick start

```bash
# 1. Clone
git clone https://github.com/nyuuyn/jboss-eap-server-usage-examples.git
cd jboss-eap-server-usage-examples

# 2. Build all modules and provision the server
mvn install -DskipTests

# 3. Start the server
mvn wildfly:run -pl server
```

The server is ready when you see:
```
WFLYSRV0025: WildFly Full 27.0.1.Final ... started in ...ms
```

```bash
# 4. Call the endpoint
curl http://localhost:8080/jboss-eap-server-usage-examples/api/hello
# {"message":"Hello, world!"}

# 5. Stop the server
mvn wildfly:shutdown -pl server
```

## Module layout

```
jboss-eap-server-usage-examples/   ← parent POM
├── war/      JAX-RS application code → .war
├── cli/      WildFly CLI configuration scripts → .jar
├── ear/      Assembles WAR into .ear
└── server/   Provisions WildFly via Galleon and deploys the EAR
```

| Module | Key technology |
|--------|---------------|
| `war` | Jakarta EE 10, JAX-RS, CDI, `@Resource` JNDI injection |
| `cli` | WildFly CLI (`configure-server.cli`), naming subsystem binding |
| `ear` | `maven-ear-plugin`, `application.xml` |
| `server` | `wildfly-maven-plugin`, Galleon layers (`jaxrs`, `cdi`, `management`) |

## Development workflow

```bash
# After changing WAR or CLI sources, rebuild and reprovision:
mvn install -DskipTests -pl war,cli  # rebuild changed modules
mvn clean install -DskipTests -pl server  # reprovision server
mvn wildfly:run -pl server

# Run tests (none yet — see docs/arc42.md §11):
mvn verify

# If a WildFly process is left running after a failed build:
# Windows:  Get-Process java | Stop-Process
# Linux:    pkill -f wildfly
```

> **Note:** `mvn wildfly:run -pl server` skips reprovisioning if `server/target/server` already exists.  
> Delete that directory (or run `mvn clean -pl server`) whenever you change CLI scripts or Galleon layers.

## Switching to JBoss EAP

JBoss EAP 7.4 is the Red Hat-supported counterpart to WildFly 23. Because EAP 7.4 targets **Jakarta EE 8** (the `javax.*` namespace), switching requires changes in every layer of the project. The table below maps each change to the file that owns it.

> **Prerequisite:** EAP artifacts are hosted on the Red Hat GA Maven repository and require a valid Red Hat subscription. Configure credentials in `~/.m2/settings.xml` (see step 1 below).

### Step 1 — Credentials (`~/.m2/settings.xml`)

```xml
<settings>
  <servers>
    <server>
      <id>redhat-ga</id>
      <username>YOUR_RH_USERNAME</username>
      <password>YOUR_RH_PASSWORD</password>
    </server>
  </servers>
</settings>
```

### Step 2 — Parent `pom.xml`

```xml
<!-- Change the version properties -->
<version.jboss.eap>7.4.0.GA-redhat-00009</version.jboss.eap>   <!-- replaces version.wildfly -->
<version.wildfly.maven.plugin>3.0.2.Final</version.wildfly.maven.plugin>

<!-- Add the Red Hat GA repository (both <repositories> and <pluginRepositories>) -->
<repository>
  <id>redhat-ga</id>
  <url>https://maven.repository.redhat.com/ga/</url>
</repository>

<!-- Replace the Jakarta EE 10 API with the Java EE 8 umbrella -->
<!-- javax:javaee-api:8.0  replaces  jakarta.platform:jakarta.jakartaee-api:10.0.0 -->
<dependency>
  <groupId>javax</groupId>
  <artifactId>javaee-api</artifactId>
  <version>8.0</version>
  <scope>provided</scope>
</dependency>
```

> **Why plugin 3.x?** `wildfly-maven-plugin:4.x` is incompatible with the EAP 7.4 Galleon feature-pack schema. Use `3.0.2.Final` with EAP 7.4.

### Step 3 — `server/pom.xml`

```xml
<!-- Replace the community feature pack with the EAP one -->
<location>org.jboss.eap:wildfly-ee-galleon-pack:${version.jboss.eap}</location>
```

Check the exact latest patch version available in the repository:  
`https://maven.repository.redhat.com/ga/org/jboss/eap/wildfly-ee-galleon-pack/`

### Step 4 — Java source files (`war/`)

All `jakarta.*` imports become `javax.*`. The affected files are:

| File | Change |
|------|--------|
| `JaxRsActivator.java` | `jakarta.ws.rs.*` → `javax.ws.rs.*` |
| `HelloResource.java` | `jakarta.ws.rs.*` → `javax.ws.rs.*`<br>`jakarta.enterprise.*` → `javax.enterprise.*`<br>`jakarta.annotation.Resource` → `javax.annotation.Resource` |

### Step 5 — `war/src/main/webapp/WEB-INF/beans.xml`

```xml
<!-- EAP 7.4 uses CDI 2.0 (Java EE 8) -->
<beans xmlns="http://xmlns.jcp.org/xml/ns/javaee"
       xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
       xsi:schemaLocation="http://xmlns.jcp.org/xml/ns/javaee
           http://xmlns.jcp.org/xml/ns/javaee/beans_2_0.xsd"
       bean-discovery-mode="annotated"
       version="2.0">
</beans>
```

### Summary of differences

| Aspect | WildFly 27 (current) | JBoss EAP 7.4 |
|--------|----------------------|---------------|
| Jakarta EE version | 10 (`jakarta.*`) | 8 (`javax.*`) |
| Feature pack | `org.wildfly:wildfly-galleon-pack` | `org.jboss.eap:wildfly-ee-galleon-pack` |
| Maven repository | Maven Central | Red Hat GA (subscription required) |
| `wildfly-maven-plugin` | 4.x | 3.x |
| API dependency | `jakarta.platform:jakarta.jakartaee-api:10.0.0` | `javax:javaee-api:8.0` |
| `beans.xml` version | CDI 4.0 | CDI 2.0 |

## Architecture

See [`docs/arc42.md`](docs/arc42.md) for the full arc42 architecture documentation, including module details, runtime views, architecture decisions, and a glossary.

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
