# Modernization Plan: Polyglot Runtime and Dependency Upgrades

**Project**: QtmShrimple

## Technical Framework

- **Web client**: React 19, Vite 7; npm
- **API server**: Express 5, Mongoose 8; Node.js (assessment environment: 24.21.0)
- **Desktop app**: Java 17, Maven project (`java-desktop/pom.xml`)
- **AI service**: Python/FastAPI; not assessed

The plan metadata uses `java` as its routing language because the Java desktop
upgrade is the first planned change. The plan also covers the separately
assessed JavaScript client and server; it does not represent a Python assessment.

## Overview

This plan organizes the evidence-backed Java runtime and JavaScript dependency
upgrade work into isolated stages. It treats reported newer package versions as
candidates—not proof of compatibility—and requires project-specific build and
test validation before accepting any upgrade. No source or dependency changes
were made while preparing this plan.

The goal is to:

- Establish a validated Java LTS target for the desktop application.
- Review and stage the assessed client and server dependency candidates,
  controlling breaking changes with focused compatibility checks.
- Run a separate dependency CVE scan; the npm assessment did not scan for CVEs.

## Assessment Evidence and Boundaries

### Confirmed evidence

- `java-desktop/pom.xml` sets `maven.compiler.release` to `17`.
- The Java AppCAT report records Java 17 and 7 issue types across 90 incidents
  (55 mandatory, 35 optional). It recommends a newer LTS Java version.
- Maven was unavailable during Java assessment, so Java build and test
  validation could not be completed.
- The JavaScript assessment inspected the root, `client/`, and `server/`
  manifests. It reports React 19/Vite 7 and Express 5/Mongoose 8, with
  patch/minor and potentially breaking major-version update candidates.
- That npm check does not validate source compatibility or scan for CVEs.

### Candidates, not validated outcomes

The JavaScript report's candidates are based on the manifests and registry
versions observed on 2026-12-08. Compatibility, transitive dependency effects,
lockfile reproducibility, build behavior, and runtime behavior remain
unvalidated. In particular, Vite 8, React Router 8, Mongoose 9, and Nodemailer
10 are breaking-major candidates, not approved unconditional version bumps.
The complete candidate inventory is in:
`.github/modernize/assessment/reports/report-20261208122945/js-assessment-report.md`.

The Java AppCAT report contains additional containerization/network/configuration
findings. They are not dependency or Java-runtime upgrades and are outside this
plan's upgrade scope; this plan does not claim to resolve them.

## Out of Scope and Prerequisites

- **Python/FastAPI AI service**: unsupported by the completed assessment.
  No Python dependency, CVE, compatibility, or runtime findings are inferred.
  Assess this service and create a separately scoped upgrade plan before
  claiming the entire polyglot workspace has been upgraded.
- **Java target confirmation**: Java 25 is the provisional target because the
  planning guideline identifies it as the latest stable LTS target. Confirm
  Java 25 versus Java 21 before execution, and verify desktop packaging,
  operating-system/JDK availability, and all Java dependencies. Do not execute
  the Java task until this target is confirmed.
- **Java build prerequisite**: install/select a supported JDK and Maven, then
  capture a baseline build/test result before changing the compiler target.
  Maven was missing during the assessment.
- **JavaScript validation prerequisite**: preserve and review each lockfile,
  establish baseline client/server build and test outcomes, and validate
  breaking-major candidates individually or in small compatible groups.
- **Security evidence**: the plan includes a CVE assessment/remediation task.
  No vulnerabilities are asserted by the available npm report.
- No integration-test task, cloud deployment, or infrastructure provisioning
  is included; none was requested for this upgrade plan.

## Execution Phases

1. Confirm the Java target and establish reproducible build/test baselines.
2. Upgrade the Java desktop runtime, then address assessed client and server
   dependency candidates in controlled stages.
3. Perform a separate CVE scan after dependency changes and verify the final
   builds and tests.

## Open Questions & Questionnaire

- [ ] Confirm Java target: Java 25 (provisional latest-LTS target) or Java 21.
- [ ] Confirm whether the Python/FastAPI service should receive a separate
  assessment and upgrade plan; it is not included here.
