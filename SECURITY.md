# Security Policy

## Reporting a vulnerability

Please do **not** publish exploitable security or privacy issues in a public GitHub issue. Use the repository's private **Security → Report a vulnerability** flow (GitHub Security Advisories) when enabled. If the repository owner configures an additional private security contact, that contact may be used as well.

Include affected versions, reproduction steps, impact, and any suggested mitigation. Do not include real health measurements or Bluetooth identifiers unless they are strictly necessary and sanitized.

## Scope

Security-sensitive areas include Bluetooth parsing, companion association and Android component export rules, Health Connect permission handling, inadvertent health-data logging, and release-signing configuration.

ScaleLink intentionally has no `INTERNET` permission. A change that introduces networking requires explicit security and privacy review.
