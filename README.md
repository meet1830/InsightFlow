<div align="center">

# InsightFlow

### Your AI-powered virtual data analyst

Ask questions in plain English, investigate changes in your business and download a report with the evidence behind each answer.

[![Open the live demo](https://img.shields.io/badge/Open_live_demo-087F5B?style=for-the-badge)](https://insight-flow.duckdns.org/)

Register to explore 25,000 synthetic orders. Use fictional questions only. The demo sends relevant context to Gemini.

![Java](https://img.shields.io/badge/Java-ED8B00?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-397D24?style=flat-square)
![Spring AI](https://img.shields.io/badge/Spring_AI-397D24?style=flat-square)
![Google Gemini](https://img.shields.io/badge/Google_Gemini-4459B8?style=flat-square)
![Spring Security](https://img.shields.io/badge/Spring_Security-397D24?style=flat-square)
![Spring Data JPA](https://img.shields.io/badge/Spring_Data_JPA-397D24?style=flat-square)
<br>
![React](https://img.shields.io/badge/React-146D87?style=flat-square)
![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?style=flat-square)
![Apache ECharts](https://img.shields.io/badge/Apache_ECharts-A61E4D?style=flat-square)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-336791?style=flat-square)
![Redis](https://img.shields.io/badge/Redis-B82B20?style=flat-square)
![Flyway](https://img.shields.io/badge/Flyway-BD2525?style=flat-square)
![Keycloak](https://img.shields.io/badge/Keycloak-365C79?style=flat-square)
<br>
![AWS Lightsail](https://img.shields.io/badge/AWS_Lightsail-232F3E?style=flat-square)
![Terraform](https://img.shields.io/badge/Terraform-623CE4?style=flat-square)
![Docker](https://img.shields.io/badge/Docker-086DD7?style=flat-square)
![GitHub Actions](https://img.shields.io/badge/GitHub_Actions-205EB8?style=flat-square)
![Testcontainers](https://img.shields.io/badge/Testcontainers-165C65?style=flat-square)
![Playwright](https://img.shields.io/badge/Playwright-28783C?style=flat-square)
![Prometheus](https://img.shields.io/badge/Prometheus-B93E20?style=flat-square)

[Demo walkthrough](docs/RELEASE.md) · [Features](#features) · [Architecture](#technical-architecture) · [AWS deployment](#aws-deployment) · [Run locally](docs/DEVELOPMENT.md#run-the-demo)

</div>

![InsightFlow showing monthly completed orders and the assumptions behind the chart](docs/images/trend.png)

## What is InsightFlow?

A sales dashboard tells you revenue fell last month. Your next question might be “Did we receive fewer orders, or did customers spend less per order?”

With InsightFlow, you can ask that question directly. It reads the structure of your database, writes SQL and checks the results. You can inspect the numbers, change the question and continue the conversation without writing a query yourself.

The demo uses a fictional Indian e-commerce business with **25,000 orders across six states**. Explore the available data, choose a suggested question or type your own.

## One decline, two explanations

> Investigate the sales decline in Maharashtra. Compare November 2026 with November 2025.

Start with completed orders and payments. Then ask **“What about Karnataka?”** to keep the same comparison and change the region.

Here’s what the [demo data](docs/RELEASE.md#v2-reference-values) shows after subtracting settled refunds from captured payments.

| Shipping region | Completed orders | Net revenue per order | What changed? |
| --- | ---: | ---: | --- |
| Maharashtra | 400 → 300 | ₹1,533 → ₹1,606 | Orders fell by a quarter, even as revenue per order rose. |
| Karnataka | 300 → 300 | ₹2,347 → ₹1,716 | Order volume held steady, but each order brought in less. |

The distinction matters. In Maharashtra you might investigate customer acquisition. In Karnataka you might look at product mix or discounts. The figures alone can’t tell you whether increasing marketing spend would help.

## Features

| What you can do | How it works |
| --- | --- |
| **Explore the data** | Browse tables, columns and relationships discovered from PostgreSQL. Start with a suggested question and edit it before sending. |
| **Investigate a change** | InsightFlow can check your premise and choose follow-up queries based on the results. Watch progress or cancel a running investigation. |
| **Check the answer** | Compare a chart with the underlying rows. Follow linked figures to their source cells, then inspect the SQL, dates, filters and assumptions. |
| **Define business terms** | Explain what “repeat customer” means. Use the definition once or confirm it for the team’s shared glossary. |
| **Revise a conversation** | Change an earlier question, compare versions and return to a previous branch. Your conversations stay private. |
| **Take the evidence with you** | Export selected answers or a conversation branch as a PDF. The browser builds it from saved results without rerunning the analysis. |

![A new conversation with the data explorer and four editable starter questions](docs/images/workspace.png)

## Inside an investigation

**Ask a question → Review the findings → Check the source rows → Export a report**

Completed orders shipped to Maharashtra fell from **400 to 300** between November 2025 and November 2026. Select **400** to highlight the source row, open **SQL, dates and filters** to inspect the query, then choose **Download PDF** to prepare the report.

![Maharashtra order investigation showing the question, findings, chart, highlighted source row, SQL and PDF export options](docs/images/investigation.gif)

[Try the 5–10 minute walkthrough](docs/RELEASE.md) for more questions and independently checked answers. Live responses can vary. Use synthetic questions only, since relevant business context can reach Gemini.

## Technical architecture

InsightFlow runs as one Spring Boot application with a React client. Java code coordinates each investigation. Gemini proposes queries and follow-up checks, while the backend controls database access, execution limits and which results are saved.

```mermaid
flowchart TD
    UI[React workspace] -->|REST requests| App[Spring Boot MVC]
    App -->|Progress via SSE| UI
    App -->|OpenID Connect| Auth[Keycloak]
    App -->|Sessions| Redis
    App -->|Owners and glossary| Store[(Application database)]
    App --> Workers[Investigation workers]
    Workers -->|Versions and evidence| Store
    Workers <-->|Spring AI| Gemini
    Workers -->|Proposed SQL| Guard[SQL validation]
    Guard -->|Read-only JDBC| Data[(Analytics database)]
    Data -->|Results| Workers
```

### Engineering highlights

- **SQL safety.** The server checks every generated query against the current schema and allowed operations. PostgreSQL checks names and types before execution. A restricted database role provides a second layer of protection. A corrected query goes through the same checks.
- **Adaptive analysis.** A worker can use the first result to choose up to two additional checks. For example, a drop in sales might prompt an order count comparison. The interface separates measured findings from hypotheses that still need testing.
- **Bounded work.** The hosted demo runs up to five investigations concurrently and queues four more. Local development defaults to two workers. Each investigation has 90 seconds including queue time. Individual queries have a 30-second timeout and a 10,000-row limit.
- **Private, versioned history.** The server checks ownership when loading a conversation. Reopening an answer shows the original evidence and definitions. Retrying creates a new version using current data. Analysts share access to the same synthetic business data.
- **Recovery.** Closing a browser tab leaves the investigation running. Reopening the conversation reconnects to progress updates. If the backend restarts, it marks unfinished work as interrupted so the analyst can decide whether to retry.

### Technology stack

| Area | Technologies |
| --- | --- |
| Backend and AI | Java, Spring Boot MVC, Spring AI, Google Gemini |
| Web client | React, TypeScript, Apache ECharts, Server-Sent Events |
| Data and queries | PostgreSQL, Spring Data JPA, Spring JDBC, Flyway, JSqlParser |
| Identity and sessions | Spring Security, Keycloak, OpenID Connect, Redis |
| Cloud and DevOps | AWS Lightsail, Terraform, Ubuntu Linux, Docker Compose, GitHub Actions, GitHub Container Registry, Caddy, Nginx |
| Testing | JUnit, Mockito, Testcontainers, Playwright |

### Testing and evaluation

CI uses predictable model responses and real PostgreSQL integration tests. Live model evaluations run separately because a query can execute successfully and still answer the wrong question.

An [early live evaluation](docs/features/F022-ai-evaluation.md) passed 6 of 10 cases with Gemini 3.5 Flash Lite. One miss involved a date boundary. A separate [load test](performance/RESULTS.md) with four analysts on an Apple M2 and a local model fixture measured 0.89 answers per second over 45-second scenarios. Both tests used the original 16-order dataset. See [verification on the current 25,000-order dataset](docs/features/F027-portfolio-dataset-and-guided-exploration.md) for newer results and known limitations.

## AWS deployment

[Terraform](infra/terraform/main.tf) provisions a 2 GB Lightsail instance in Sydney, a static IPv4 address and a firewall. [Docker Compose](compose.hosted.yaml) runs six services on that host. Caddy handles HTTPS and routes requests. PostgreSQL and Redis stay on the private Docker network.

```mermaid
flowchart TD
    Main[Push to main] --> CI[GitHub Actions]
    CI -->|Tests pass| Registry[GitHub Container Registry]
    Registry -->|Image pairs| Deploy
    Browser[Browser] -->|HTTPS| Proxy
    Terraform -.->|Provisions| Host
    subgraph Host["AWS Lightsail · Ubuntu Linux"]
        Deploy[systemd timer and deploy script] -->|Update| UI[Nginx and React]
        Deploy -->|Update| App[Spring Boot]
        Proxy[Caddy] --> UI
        Proxy --> App
        Proxy --> Auth[Keycloak]
        Auth --> DB[(PostgreSQL)]
        App --> DB
        App --> Cache[(Redis)]
    end
    App <-->|Spring AI| Gemini[Google Gemini]
```

### CI/CD and recovery

- **Build and publish.** [GitHub Actions](.github/workflows/ci.yml) runs backend, frontend, infrastructure and smoke tests before publishing both images. Each backend image identifies its matching frontend by digest.
- **Deploy and verify.** Every 15 minutes, the [deployment script](infra/hosted/deploy) checks for a new image pair. It verifies the installed configuration, starts the containers and checks the API, web client and Keycloak discovery endpoint. A single host keeps costs low but can cause brief interruptions during updates.
- **Monitor the host.** Check container health, memory pressure and restart counts on the server. AWS Budgets tracks account-wide spending against a monthly budget.
- **Roll back and restore.** If a release fails health checks, the script attempts to restore the previous pair. Image rollback cannot undo database migrations. The operator can [back up the databases and configuration](infra/hosted/backup) over SSH with age encryption and [test a restore](infra/hosted/verify-backup) in an isolated PostgreSQL container.

In a live reboot rehearsal, the API reported healthy within **69 seconds** of the reboot request returning. All six containers were running and the saved answer counts matched. A separate rollback rehearsal verified both previous image digests before returning to the latest release.

See the [AWS runbook](docs/AWS.md) for provisioning, deployment, backup and teardown. [GitHub Releases](https://github.com/meet1830/InsightFlow/releases) track tagged versions independently of deployments from main.

## Documentation

- [Developer guide](docs/DEVELOPMENT.md) covers Docker setup, Gemini configuration, local development and tests.
- [Architecture and API walkthrough](docs/RELEASE.md#architecture) traces a request from submission to saved evidence.
- [Operating limits](docs/RELEASE.md#operating-limits) covers demo credentials, model quota and hosting considerations.
- [Roadmap](docs/ROADMAP.md) and [feature records](docs/PROGRESS.md#done) document the four milestones and design decisions.
