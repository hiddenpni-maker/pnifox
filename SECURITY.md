# Security Policy / سیاست امنیت

## Supported Versions

Only the latest release on the `main` branch receives security updates and bug fixes. Users should update to the latest GitHub Release or use the built-in in-app updater (which verifies `SHA-256` checksums against `SHA256SUMS.txt` / `SHA256SUMS-windows.txt`).

## Built-In Privacy & Hardening Practices

- **Strict Localhost Binding:** Proxy ports bind strictly to `127.0.0.1` unless **Allow LAN** is explicitly enabled by the user.
- **Per-Session Control API Secret:** The internal Windows Clash API uses a random per-session Bearer secret.
- **Windows Storage ACLs & Secure Cleanup:** `%APPDATA%\pnifox` restricts NTFS access to the current user, and temporary runtime config files are wiped on disconnect.
- **Log & Diagnostics Redaction:** Bearer tokens, passwords, `private_key`, `auth_key`, and URI credentials are redacted when exporting diagnostics via **Copy Diagnostics**.
- **Release Integrity Verification:** In-app updates verify `SHA-256` digests before launching the Android PackageInstaller or Windows installer.

## Reporting a Vulnerability / گزارش آسیب‌پذیری امنیتی

Please **do not open a public GitHub Issue** for sensitive security vulnerabilities (key leaks, privilege escalation, code execution, updater bypasses, or proxy exposure).

Instead:
1. Check whether GitHub Security Advisories (**Security -> Advisories -> Report a vulnerability**) are enabled on the repository.
2. Otherwise, contact the maintainer directly via the official community channel linked on the repository (`@otaqe_pni`) with `[SECURITY]` in your message, steps to reproduce, and affected version/platform.

We aim to acknowledge reports promptly and release patched builds before public disclosure.
