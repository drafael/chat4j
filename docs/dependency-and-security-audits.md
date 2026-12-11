# Dependency and security audits

Run these checks from the repository root.

## Test coverage

Generate the JaCoCo report and enforce core non-UI coverage gates:

```bash
mvn -Pcoverage verify
```

## Software bill of materials

Generate CycloneDX SBOM files at `target/bom.xml` and `target/bom.json`:

```bash
mvn -Psbom verify
```

## Dependency vulnerabilities

Run OWASP Dependency-Check. The build fails for vulnerabilities with CVSS scores of 7 or higher.

```bash
NVD_API_KEY=your-nvd-api-key mvn -Pdependency-audit verify
```

Set the repository Actions secret `NVD_API_KEY` before running the [Security Audit workflow](../.github/workflows/security.yml). CI requires the key to avoid unauthenticated NVD rate limits. The **Refresh vulnerability database** step updates and caches the database before **Scan Maven dependencies** uses it. A refresh failure is not a vulnerability finding. The scan uploads HTML and JSON reports even if a finding fails the CVSS gate.

The workflow also publishes a separate `packaged-asset-reports` artifact. The npm report queries OSV for the exact package versions listed in [Third-Party Notices](../THIRD_PARTY_NOTICES.md) and fails its job when it finds a match. Update each `pkg:npm` entry when replacing its vendored assets. The Chromium report compares the version resolved by JCEF with Chrome for Testing Stable. A version lag is a warning, not a determination that a CVE affects the app. Check the loaded native version separately when testing a packaged update, including with a cached installation.

The optional Mermaid CLI used for Publication PDF export is installed separately. The bundled Mermaid update does not patch it or its Chromium executable. Keep both tools current and use a patched Mermaid dependency in the CLI.

## Available updates

Check Maven dependencies and plugins for newer versions:

```bash
mvn versions:display-dependency-updates versions:display-plugin-updates
```

Dependabot is configured in [`.github/dependabot.yml`](../.github/dependabot.yml) for Maven and GitHub Actions updates.
