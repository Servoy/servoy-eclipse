# Review Summary — SVY-21859: XmlReader plugin is vulnerable to XXE

**Risk: LOW.** Worst finding: entities declared only in an external DTD (e.g. `&nbsp;` in XHTML) now silently drop out. This is an intended trade-off with no security impact.

Scope: `servoy-extensions`, commits `2ee63484` and `8bbfadc3` (`2ee63484^..8bbfadc3`).
Release-target check: MATCH. The commits are on `origin/release` (2026.12) and `origin/lts_2026` (tag `2026.3.3`).

## Manual test plan

**Verifying the fix**
1. Call `plugins.XmlReader.readXmlDocumentFromString('<?xml version="1.0"?><!DOCTYPE r [<!ENTITY x SYSTEM "file:///etc/hostname">]><r>&x;</r>')[0].getTextValue()`. Expect empty text, not the file content.
2. Repeat with a temp file through `readXmlDocumentFromFile`.
3. POST that XML body to `/servoy-service/pdf_forms/pdf_process_data?action_id=<valid>`. Expect no file content in any stored value or response.
4. Parse a billion-laughs payload. Expect `null` and a log line, with no hang.

**Regression checks**
1. Parse a normal XML document without a DOCTYPE and compare with the previous build.
2. Parse a document with an internal-subset entity and with a plain DOCTYPE. Expect it to parse and the entity to expand.
3. Parse an XHTML document using `&nbsp;` (external DTD only). The character is dropped, which is intended.
4. Submit an XFA XML body to PDFServlet and check the values are read.
5. Check encodings ISO-8859-1, UTF-8 with BOM and UTF-16.

Automated: `XmlReaderProviderTest`, `SecureXmlParityTest`, `PDFServletTest` in `com.servoy.extensions` (JUnit 6), also on `lts_2026` (JDK 21). They were not run during the review.

## Possible improvements / follow-ups
- Add a release note: solutions relying on external entities or an external DTD now get empty text, or `null` for an undefined entity, with no error.
- Entity expansion is bounded only by JDK defaults (about 50M characters total). Consider `jdk.xml.totalEntitySizeLimit` for the unauthenticated PDFServlet endpoint (Low, pre-existing).
- A non-JDK JAXP provider on a customer classpath would make XmlReader return `null` (fail closed, Low).
- `SecureXmlParityTest` uses reflection to reach both `SecureXml` copies, against the AGENTS.md convention. Either document the exception or use `SecureXmlTestAccess`.
- The ticket also asked to check `servoy-client`. A grep found no production XML parse sites there, but no separate case was confirmed.
- The first commit message says DOCTYPE is no longer parsed, which the second commit reverses. Do not cherry-pick the first commit alone.
