# Direct dependencies and known-vulnerability review (D316, 2026-11-14)

Method: the declared direct dependencies of `pom.xml` and `package.json`, with the version that resolves in this repository (Maven local repository of the build, Spring Boot 4.1.2 BOM). Nothing was fetched and no scanner was run: the "known critical CVE" column is from the reviewer's own knowledge only and is NOT a substitute for a scanner. Nothing is pinned speculatively; versions are those the BOM or the manifest already choose.

**Owner action (not done here, needs network and a CI job):** run `mvn org.owasp:dependency-check-maven:check` (or OSV-Scanner / Dependabot / `npm audit --omit=dev`) in CI and fail the build on CVSS >= 9.0, and enable GitHub Dependabot alerts for the repository. This file lists what to watch.

## Backend (Maven, Java 21)

| Dependency | Version | Source | Known critical CVE identified from knowledge | Note |
|---|---|---|---|---|
| spring-boot-starter-parent (BOM) | 4.1.2 | pom parent | none identified | Decides Spring Framework, Spring Security 7.1.2, Tomcat 11.0.x, Jackson 3.1.7, Hibernate, Flyway 12.4.0, HikariCP |
| spring-boot-starter-web | BOM | | none identified | Embedded Tomcat; request size, header size and swallow limits set in `config/application-prod.yml` (D314) |
| spring-boot-starter-security-oauth2-resource-server | BOM | | none identified | Spring Security 7.1.2 |
| spring-boot-starter-security-test (test) | BOM | | n/a | |
| spring-boot-starter-data-jpa | BOM | | none identified | Legacy H2-era package only; `ddl-auto: none` in prod |
| spring-boot-starter-validation | BOM | | none identified | |
| spring-boot-starter-actuator | BOM | | none identified | Exposure limited to `health,info` in prod; only `health/**` is anonymous |
| spring-modulith-starter-core / -test | 2.1.2 (BOM import) | | none identified | |
| spring-boot-starter-flyway, flyway-core, flyway-database-postgresql | BOM / 12.4.0 | | none identified | Migrations run by a separate owner step in prod |
| com.h2database:h2 (runtime) | 2.4.240 | | none identified for this version (the H2 console RCE class, CVE-2021-42392 and relatives, affected versions below 2.0.206) | Still on the runtime classpath for the local/demo profile; the console is disabled in prod (`spring.h2.console.enabled=false`), checked by preflight |
| org.postgresql:postgresql (runtime) | 42.7.14 | | none identified (the SQL-injection issue CVE-2024-1597 in `preferQueryMode=simple` was fixed in 42.7.2) | Do not set `preferQueryMode=simple` |
| springdoc-openapi-starter-webmvc-ui | 3.2.0 | pom property | none identified | Swagger UI and api-docs are disabled in prod |
| com.google.cloud:google-cloud-pubsub | 1.160.0 | pom | none identified | Brings gRPC 1.84.1 and protobuf transitively |
| com.google.cloud:google-cloud-storage | 2.78.0 | pom | none identified | |
| io.zonky.test:embedded-postgres (test) | 2.2.2 | pom | n/a (test only) | |
| archunit-junit5 (test) | 1.5.1 | pom | n/a (test only) | |
| jib-maven-plugin (build) | 3.5.2 | pom | n/a (build only) | |
| spring-boot-starter-test, -webmvc-test (test) | BOM | | n/a | |

Transitive items worth a scanner's attention because they handle untrusted input: Tomcat (HTTP parsing), Jackson (JSON; read constraints added in D314), the Nimbus JOSE library used by Spring Security for JWTs, gRPC/Netty from the Google clients.

## Frontend (npm)

| Dependency | Range | Known critical CVE identified from knowledge | Note |
|---|---|---|---|
| react, react-dom, react-is | ^19.0.1 / ^19.3.1 | none identified | |
| vite, @vitejs/plugin-react, @tailwindcss/vite, tailwindcss, autoprefixer, esbuild | ^8.3.0 / ^6.1.1 / ^4.3.3 / ^10.4.21 / ^0.28.0 | none identified | Dev server only; never exposed in production |
| firebase, firebase-admin, @firebase/eslint-plugin-security-rules | ^13.3.0 / ^14.5.1 / ^0.0.2 | none identified | Web SDK keys in `firebase-applet-config.json` are public identifiers by design |
| @google/genai | ^3.2.0 | none identified | |
| express | ^4.21.2 | none identified for 4.21.2 (older 4.x had path-to-regexp ReDoS and open-redirect fixes) | Express 4 is in maintenance; keep the range at >= 4.21.2; the legacy `server.ts` only |
| ws | ^8.22.2 | none identified (CVE-2024-37890 DoS fixed in 8.17.1) | |
| dotenv, motion, lucide-react, qrcode.react, recharts | various | none identified | |
| eslint, typescript, vitest, jsdom, tsx, @testing-library/*, @types/* | dev | n/a (development only) | |

Hygiene notes: `package-lock.json` was reported out of sync with the manifest (docs/BLOCKERS.md, Pass 2); regenerate it in its own PR so a scanner can read it. Keep `npm ci` in CI once that is done.
