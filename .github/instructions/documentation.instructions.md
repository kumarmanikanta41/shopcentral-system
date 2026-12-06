---
applyTo: 'docs/**/*.md'
---
# Documentation Instructions

- Keep architecture and security documentation accurate to repository evidence. Label design targets, implemented behavior, test results, and unverified assumptions separately.
- Update the directly related architecture, API, database, test, and security documents when a code change materially changes them. Avoid duplicating canonical explanations.
- Use relative links between Markdown documents and verify target paths after moving/adding files.
- For security docs, distinguish a confirmed code issue from a design gap or unverified control. Do not describe a checklist or intended control as implemented without evidence.
- Keep diagrams aligned with service ownership, the API Gateway boundary, data flows, and deployment responsibilities.
- Avoid recording credentials, personal information, real payment details, internal-only endpoint secrets, or transient local machine paths.
