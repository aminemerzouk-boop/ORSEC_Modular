# ORSEC next-sprint readiness audit

**Date:** 2026-12-16

**Scope:** repository source inspection for incident photos, the humanitarian workspace, and public SMS alerts. This is a code review, not an operational/security certification. The recent gallery responsiveness/transfer changes are source-level only until rebuilt and exercised on Windows.

## Executive summary

- **Photo archive:** a real authenticated PC07 archive and client-side durable queue exist. The UI issue reported during upload is being addressed with background tasks, explicit progress, clearer server errors, backoff and a manual retry path. End-to-end Windows verification remains outstanding.
- **Humanitarian workspace:** a narrow, useful ORSEC Tichy Measure 05 workflow exists for the Algerian Red Crescent. It supports command-post task assignment and partner status/report updates. It is not yet a general multi-NGO system or an external partner-system integration.
- **Teacher demo data:** the presentation dataset seeds fictional incidents and operational records, but source inspection found no seeded archive photos or humanitarian partner tasks. Bring a safe training JPEG/PNG and create the partner task during the demo.
- **SMS to phones in a danger area:** not implemented. The alert feature currently distributes ORSEC messages to application roles over the local ORSEC service. There is no SMS provider client, phone-recipient register, consent/opt-out workflow, or code connecting zone geometry to a public phone recipient list.

## Photo archive — implemented and remaining

### In the code

- A per-account client archive stores pending image files and metadata separately from the incident record. JPEG/PNG files are checked, resized, converted to JPEG and queued locally; upload is gated on the incident being visible at PC07. Client TLS uses the approved PC07 certificate fingerprint. See `core/src/main/features/platform/java/dz/orsec/core/MediaArchiveClient.java`.
- The PC07 server requires an authenticated session, checks incident access, limits uploads to 5 MiB, validates the actual image and SHA-256, persists a blob/index entry and records media audit events. See `core/src/main/features/platform/java/dz/orsec/core/MediaArchive.java` and `ServerHost.java` (`/api/media/*`).
- Current source limits the selected source to 15 MiB and 40 megapixels, samples large images while decoding, targets a 2048-pixel maximum dimension, and caps the queued output at 5 MiB.
- The gallery lists shared and local pending items, displays metadata and a preview, and offers manual synchronization. See `core/src/main/features/registry/java/dz/orsec/core/IncidentGalleryPane.java`.

### User-reported issue and current source change

The user reported that upload appeared to stall, and that the window repainted only after resize. The source has been changed to perform image work off the JavaFX application thread, show a live elapsed/progress row, explicitly request UI pulses, show per-photo upload percentages and server rejection/timeout messages, retry automatically with backoff, and let a manual sync retry immediately. A queued file remains local until PC07 confirms the upload. These changes have **not** yet been compiled or run in the user's Windows environment.

### Still needed

1. Rebuild the latest source on Windows and test a normal JPEG, a large phone image, a PNG, an invalid file, offline queueing, and a successful PC07 upload. Confirm the window updates without resizing.
2. Verify expected responses for 400/401/403/413/503, timeout, retry, server restart, and duplicate submission; make sure the gallery clearly distinguishes **saved locally**, **sending**, and **confirmed shared**.
3. Decide a retention/deletion policy and whether server/client blobs require application-level encryption at rest. Existing transport protection and per-profile filesystem access are not the same as encryption at rest.
4. Add a gallery UI test and an HTTP integration test against an isolated authenticated PC07 fixture. The new source regression test is included in `tests/MediaArchiveClientTest.java`; it has not been executed here.

## Humanitarian workspace — implemented and remaining

### In the code

- `HumanitarianWorkspace.java` is specifically scoped to **Tichy ORSEC Measure 05** and the Algerian Red Crescent.
- Responsible-crisis accounts on PC01/PC06 can assign a task; the partner account is restricted to PC06 and the configured Red Crescent organization.
- The partner can accept/refuse, start and finish an assigned task, and send availability/team, stock, and distribution reports. Account identity and task transitions are validated in the server path; operational actions are attributed to the authenticated account.
- Data uses the ORSEC local/server synchronization path; it can remain queued locally when disconnected.

### Still needed for a broader operational module

1. Generalize organizations, measures and task permissions if other NGOs/partners are in scope; today this is one configured organization and measure.
2. Add a connector/defined import-export contract if the Red Crescent has an external system to integrate. No such external partner API adapter is present in the desktop dependencies or feature source.
3. Decide whether partner updates should remain time-stamped reports or become a stock ledger with receipts, movement history, reconciliation and audit of adjustments. The current form captures reported quantities; it is not a warehouse transaction system.
4. Define partner task notifications, escalation and acknowledgements across disconnected clients; currently users see work through the ORSEC application and synchronization.
5. Add optional evidence/document workflows and retention rules only after deciding what data the partner is permitted to share.
6. Add dedicated humanitarian workflow tests. A source search found no tests referencing `HumanitarianWorkspace`; cover role boundaries, task transitions, report validation, offline sync and duplicate operations.

## SMS alerts to phones in a danger zone — missing from current source

The existing ORSEC alert flow creates application `MESSAGE` records for selected ORSEC posts and tracks in-app receipt/acknowledgement stages. The alert editor explicitly describes notification over the local ORSEC network (`RecordEditor.alertForm`); `TichyAlerts` maps an alert to ORSEC role recipients. It does **not** call an SMS gateway.

Repository searches found no SMS/SMPP/Twilio/Vonage adapter, provider SDK/configuration, dedicated mobile-number field/registry, phone verification/consent model, opt-out handling, or provider delivery callback workflow. The existing Tichy GIS supports drawing/importing point, line and polygon records, but these shapes are not connected to a recipient selector or phone delivery service. An SMS API also cannot identify every handset currently inside a polygon: targeting needs a consented contact tied to a known area/address, or a separate carrier-operated cell-broadcast/geofencing service and agreement.

### Minimum safe SMS MVP (recommended)

1. **Choose the channel:** select an SMS aggregator that supports the required Algerian carriers, sender ID and delivery callbacks. Obtain sandbox/test credentials and document provider limits/costs before live credentials.
2. **Create a protected contact register:** normalized E.164 number (Algerian `+213`), verified ownership, consent/source/time, preferred language, area/address association, active/suppressed status, and deletion/retention workflow. Do not infer a phone's live location from its number.
3. **Connect verified zones to recipients:** use a verified event polygon or explicit affected-area list; include boundary rules, duplicate suppression, stale-location handling, previewed recipient counts, and an operator override with reason.
4. **Add an approval and template flow:** authorized PC01 review, preview, French/Arabic copy, clear source/time/instructions, test/dry-run mode, rate limits, idempotency key, and cancellation/rectification path.
5. **Build a durable outbox/provider adapter:** queued/sending/accepted/delivered/failed/unknown states per recipient, backoff for temporary errors, no blind duplicate sends, signed delivery callbacks, audit trail, and suppression of opt-outs/invalid numbers.
6. **Pilot safely:** sandbox first, then a small explicitly opted-in test group. Do not enable public sending until data protection, emergency approval and provider routing are agreed.

## Suggested next-sprint order and acceptance gates

### P0 — close the photo upload defect

- On Windows, upload a small JPEG, a phone-sized JPEG/PNG, then test an offline queue and reconnect. The UI remains responsive and changes without window resize.
- Progress names the current stage and reports transfer percentage; failure shows a useful HTTP/network reason; manual retry can proceed immediately; server confirmation moves the item from local pending to shared.
- Verify repeat attempts do not create duplicate blobs (stable client upload ID + hash) and run the new `MediaArchiveClientTest` plus an authenticated server integration test.

### P1 — strengthen humanitarian operations

- Add in-app partner notifications for newly assigned tasks and approaching deadlines, with acknowledgement and escalation for overdue work.
- Replace stock snapshots with an auditable movement ledger for receipts, transfers, distributions and reconciliation; keep reported counts distinct from verified inventory.
- Add role/transition/offline-sync tests. Prepare multi-organization configuration only if additional partner organizations are confirmed for scope.

### P1 — SMS sandbox foundation (only if provider is selected)

- Fake-provider tests cover dry-run, idempotency, rate limits, timeout/retry and callback verification.
- Contact phone numbers are masked in ordinary views/logs; only explicitly verified/consented test contacts can be selected.
- A zone-preview step shows the exact number and categories of recipients before authorized approval; no message can go live from an unapproved draft.

### P2 — pilot and operations

- Test 0/1/many recipients, duplicates, opt-outs, invalid numbers, boundary points and stale location records.
- Reconcile provider message IDs and delivery callbacks; dashboard separates accepted by gateway from delivered to handset.
- Document provider outage procedure, alternate channel, emergency authority and data retention.

## Key decisions needed before live SMS

- Which aggregator/carriers and sender ID? Is there an Algerian regulatory/contract approval path?
- Where do phone numbers and consent records come from, who maintains them, and how often is area/address data refreshed?
- Do we target registered residences/declared areas (possible with ORSEC data) or true live handsets in cellular cells (requires carrier service)?
- Who may approve a public alert, what template languages are required, and what is the opt-out/retention policy?
- Is the next sprint a sandbox demonstrator or a real public-alert pilot? They have different safety and compliance gates.
