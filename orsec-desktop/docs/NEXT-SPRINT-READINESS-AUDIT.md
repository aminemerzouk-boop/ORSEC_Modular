# ORSEC next-sprint readiness audit

**Date:** 2026-12-16

**Scope:** repository source inspection for incident photos, the humanitarian workspace, and public SMS alerts. This is a code review, not an operational/security certification. The recent gallery responsiveness/transfer changes are source-level only until rebuilt and exercised on Windows.

## Executive summary

- **Photo archive:** an authenticated shared-service archive and client-side durable queue exist. The gallery now treats durable local save/preview as one completion and server transfer as a separate background task with its own status. End-to-end Windows verification remains outstanding.
- **Humanitarian workspace:** the **Solidarité et ravitaillement** module (`solidarite-ravitaillement`) owns the “Espace humanitaire” page and task/report permissions; the page is not a separate module. The configured workflow serves the Algerian Red Crescent; it is not yet a general multi-NGO system or an external partner-system integration.
- **Teacher demo data:** the presentation dataset seeds fictional incidents and operational records, but source inspection found no seeded archive photos or humanitarian partner tasks. Bring a safe training JPEG/PNG and create the partner task during the demo.
- **SMS to phones in a danger area:** not implemented. The alert feature currently distributes ORSEC messages to internal application recipients over the local ORSEC service. There is no SMS provider client, phone-recipient register, consent/opt-out workflow, or code connecting zone geometry to a public phone recipient list.

## Photo archive — implemented and remaining

### In the code

- A per-account client archive stores each photo in the local file cache and its pending metadata separately from the incident record, retaining a previewable local copy after transfer. JPEG/PNG files are checked, resized, converted to JPEG and queued locally; upload is gated on the incident being visible through the assigned module. Client TLS uses the pinned shared-service certificate fingerprint. See `core/src/main/features/platform/java/dz/orsec/core/MediaArchiveClient.java`.
- The shared ORSEC service requires an authenticated session, checks incident access, limits uploads to 5 MiB, validates the actual image and SHA-256, persists a blob/index entry and records media audit events. See `core/src/main/features/platform/java/dz/orsec/core/MediaArchive.java` and `ServerHost.java` (`/api/media/*`).
- Current source limits the selected source to 15 MiB and 40 megapixels, samples large images while decoding, targets a 2048-pixel maximum dimension, and caps the queued output at 5 MiB.
- The gallery lists shared and local pending items, displays metadata and a preview, and offers manual synchronization. See `core/src/main/features/registry/java/dz/orsec/core/IncidentGalleryPane.java`.

### User-reported issue and current source change

The user reported that the gallery still lagged and that photos were not uploading. Image validation/compression and durable queue writes remain off the JavaFX thread; local rows and previews do not wait for a network request. In the isolated teacher-presentation profile, the gallery skips remote media listing and download, blocks real photo uploads from the sync path, and shows a clearly labelled simulated progress animation. The file remains local and pending; the shared service receives no photo and no shared confirmation is recorded. Normal profiles retain the authenticated shared-service transfer path, which must be verified on Windows before operational use.

### Still needed

1. Rebuild the latest source on Windows and test a normal JPEG, a large phone image, a PNG, an invalid file, offline queueing, and a successful upload to the shared service. Confirm the window updates without resizing.
2. Verify expected responses for 400/401/403/413/503, timeout, retry, service restart, and duplicate submission; make sure the gallery clearly distinguishes **saved locally**, **sending**, and **confirmed shared**.
3. Decide a retention/deletion policy and whether server/client blobs require application-level encryption at rest. Existing transport protection and per-profile filesystem access are not the same as encryption at rest.
4. Add a gallery UI test and an HTTP integration test against an isolated authenticated service fixture. The new source regression test is included in `tests/MediaArchiveClientTest.java`; it has not been executed here.

## Humanitarian workspace — implemented and remaining

### In the code

- **Solidarité et ravitaillement** (`solidarite-ravitaillement`) is one of the 14 account-assigned modules and owns humanitarian routing and task/report permissions.
- **“Espace humanitaire” is a page/navigation label, not a separate module.** Its access is routed and authorized through Solidarity, not through a numeric Tichy measure. Server-side domain rules live in `HumanitarianModule.java`; `HumanitarianWorkspace.java` is the JavaFX view, and platform/server code no longer depends on that view.
- Partner accounts are restricted to the Solidarity module and the configured Red Crescent organization. Other authorized profiles can coordinate tasks when their account is assigned to Solidarity; assignment is no longer expressed as PC06.
- The partner can accept/refuse, start and finish an assigned task, and send availability/team, stock, and distribution reports. Account identity and task transitions are validated in the server path; operational actions are attributed to the authenticated account.
- New task/report records do not require `measureCode=05`. Existing task fields are retained as historical data but no longer determine access. On load, a legacy partner assignment of `TICHY_MEASURE_05` migrates to Solidarity; legacy PC/post account data is converted to canonical module assignments and the old post field is discarded.
- Data uses the shared ORSEC service and module-specific synchronization path; it can remain queued locally when disconnected.

### Still needed for a broader operational module

1. Generalize organizations and partner permissions if other NGOs/partners are in scope; today this is one configured organization.
2. Add a connector/defined import-export contract if the Red Crescent has an external system to integrate. No such external partner API adapter is present in the desktop dependencies or feature source.
3. Decide whether partner updates should remain time-stamped reports or become a stock ledger with receipts, movement history, reconciliation and audit of adjustments. The current form captures reported quantities; it is not a warehouse transaction system.
4. Define partner task notifications, escalation and acknowledgements across disconnected clients; currently users see work through the ORSEC application and synchronization.
5. Add optional evidence/document workflows and retention rules only after deciding what data the partner is permitted to share.
6. Extend the focused `HumanitarianModuleTest` with authenticated end-to-end/offline-sync scenarios and duplicate-operation coverage; the current regression checks cover Solidarity assignment, routing, authorization, reports, transitions and legacy account migration.

## SMS alerts to phones in a danger zone — missing from current source

The existing ORSEC alert flow creates application `MESSAGE` records for selected internal recipient contexts and tracks in-app receipt/acknowledgement stages. Some historical alert paths still carry legacy `Role`/post values behind the module adapter; those values are not account assignments. The alert editor explicitly describes notification over the local ORSEC network (`RecordEditor.alertForm`); `TichyAlerts` maps an alert to application recipients. It does **not** call an SMS gateway.

Repository searches found no SMS/SMPP/Twilio/Vonage adapter, provider SDK/configuration, dedicated mobile-number field/registry, phone verification/consent model, opt-out handling, or provider delivery callback workflow. The existing Tichy GIS supports drawing/importing point, line and polygon records, but these shapes are not connected to a recipient selector or phone delivery service. An SMS API also cannot identify every handset currently inside a polygon: targeting needs a consented contact tied to a known area/address, or a separate carrier-operated cell-broadcast/geofencing service and agreement.

### Minimum safe SMS MVP (recommended)

1. **Choose the channel:** select an SMS aggregator that supports the required Algerian carriers, sender ID and delivery callbacks. Obtain sandbox/test credentials and document provider limits/costs before live credentials.
2. **Create a protected contact register:** normalized E.164 number (Algerian `+213`), verified ownership, consent/source/time, preferred language, area/address association, active/suppressed status, and deletion/retention workflow. Do not infer a phone's live location from its number.
3. **Connect verified zones to recipients:** use a verified event polygon or explicit affected-area list; include boundary rules, duplicate suppression, stale-location handling, previewed recipient counts, and an operator override with reason.
4. **Add an approval and template flow:** review by an authorized Secrétariat général account, preview, French/Arabic copy, clear source/time/instructions, test/dry-run mode, rate limits, idempotency key, and cancellation/rectification path.
5. **Build a durable outbox/provider adapter:** queued/sending/accepted/delivered/failed/unknown states per recipient, backoff for temporary errors, no blind duplicate sends, signed delivery callbacks, audit trail, and suppression of opt-outs/invalid numbers.
6. **Pilot safely:** sandbox first, then a small explicitly opted-in test group. Do not enable public sending until data protection, emergency approval and provider routing are agreed.

## Suggested next-sprint order and acceptance gates

### P0 — close the photo upload defect

- On Windows, confirm each photo becomes visible and previewable via **Afficher la photo sélectionnée** as soon as its durable local save completes, without waiting for the shared service. Then test JPEG/PNG, an offline queue and reconnect; the window must remain responsive without resizing.
- Local-save success and remote transfer state stay distinct. Progress names the transfer stage and percentage; failure shows a useful HTTP/network reason; manual retry can proceed immediately; only shared-service confirmation changes the item from local pending to shared.
- Verify repeat attempts do not create duplicate blobs (stable client upload ID + hash) and run the new `MediaArchiveClientTest` plus an authenticated server integration test.

### P1 — strengthen humanitarian operations

- Add in-app partner notifications for newly assigned tasks and approaching deadlines, with acknowledgement and escalation for overdue work.
- Replace stock snapshots with an auditable movement ledger for receipts, transfers, distributions and reconciliation; keep reported counts distinct from verified inventory.
- Add module-context/transition/offline-sync tests. Prepare multi-organization configuration only if additional partner organizations are confirmed for scope.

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
