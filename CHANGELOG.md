1.2.2-SNAPSHOT (WIP)
==================

New functionality:
* [OLMIS-8467](https://openlmis.atlassian.net/browse/OLMIS-8467): Added the schema for population-based vaccine forecasting: population segments, forecasting settings per program and product (doses per target, coverage, wastage, buffer months), supply ratios, and forecasts with their line items, status changes and rejections, each in its own table. Demo data adds three population segments. No endpoints yet.
* [OLMIS-8468](https://openlmis.atlassian.net/browse/OLMIS-8468): Added the forecasting configuration API: `/api/populationSegments`, `/api/forecastingSettings` and `/api/supplyRatios`, each with create, update, delete, get and search (settings by program and product, supply ratios by vaccine and supply), all requiring VACCINE_FORECAST_MANAGE. Request bodies are checked against the same limits as the database. A population segment used by a forecasting setting or a forecast can't be deleted. A forecasting setting needs a product with a commodity type, and a program can forecast only one product per commodity type, because requisitions take the ideal stock amount per commodity type. Both products of a supply ratio must exist, and its supply product needs a commodity type too. Each resource has a `/{id}/auditLog` endpoint listing the changes made to it.
* [OLMIS-8478](https://openlmis.atlassian.net/browse/OLMIS-8478): The forecasting rights are defined by the referencedata service: VACCINE_FORECAST_MANAGE for the configuration endpoints, and VACCINE_FORECAST_PREPARE, VACCINE_FORECAST_SUBMIT, VACCINE_FORECAST_AUTHORIZE and VACCINE_FORECAST_APPROVE for the forecast endpoints to come. Deploy a referencedata release that includes OLMIS-8478 first: until then, every user request to these endpoints fails, because the right can't be found.
* [OLMIS-8469](https://openlmis.atlassian.net/browse/OLMIS-8469): Added `POST /api/forecasts/prepare`, which computes a population-based forecast for a facility, program and target year, requiring VACCINE_FORECAST_PREPARE for that program and facility. Each product of the program with a forecasting setting gets a vaccine line item: target population, annual demand with the exact wastage factor 100 / (100 − wastage %), buffer stock from the setting's buffer months, and the forecasted amount. Each supply reached through a supply ratio gets a line item summed over the vaccines, with vials rounded up before the ratio is applied. The catchment population comes from the request or else from the facility's `extraData.catchmentPopulation`. Preparing again recalculates a DRAFT or REJECTED forecast; a forecast in any other status is refused. The response names the program's products that have no forecasting setting.
* [OLMIS-8470](https://openlmis.atlassian.net/browse/OLMIS-8470): Added the forecast workflow. `POST /api/forecasts/{id}/submit`, `/authorize`, `/approve` and `/reject` each refuse a forecast in the wrong status with 400 and record a status change. Submit takes a DRAFT or REJECTED forecast and requires VACCINE_FORECAST_SUBMIT; on a program that skips authorization, it authorizes the forecast too. Authorize takes a SUBMITTED forecast to the supervisory node of its facility and program and requires VACCINE_FORECAST_AUTHORIZE. Approve and reject take an AUTHORIZED or IN_APPROVAL forecast and require VACCINE_FORECAST_APPROVE through a role at the node the forecast waits at. Approval ends at a node with a supply line for the program or without a parent, and otherwise moves the forecast to the parent node; an APPROVED forecast can't be rejected. A rejection needs at least one rejection reason, and preparing a REJECTED forecast returns it to DRAFT. Also added `GET /api/forecasts` (search by facility, program, target year and status, limited to the programs and facilities the user holds a forecast right for, or all of them with VACCINE_FORECAST_MANAGE), `GET /api/forecasts/forApproval`, `GET /api/forecasts/{id}` with line items and the status history including rejections, `DELETE /api/forecasts/{id}` for a DRAFT (VACCINE_FORECAST_PREPARE) and `GET /api/forecasts/{id}/auditLog` (VACCINE_FORECAST_MANAGE).

Improvements:
* [OLMIS-8468](https://openlmis.atlassian.net/browse/OLMIS-8468): A request body that fails validation returns 400 `buq.error.validation.field.invalid` naming the invalid field, instead of Spring's exception text. A body that can't be read, such as an unknown enum value, returns 400 `buq.error.request.body.unreadable` in the usual error format.
* [OLMIS-8464](https://openlmis.atlassian.net/browse/OLMIS-8464): BUQ right checks now apply to the program and facility a request acts on. Before, a user holding a BUQ right for any program or facility passed the check everywhere.
  * Prepare, view, save, submit, authorize, delete, download and the most recent rejection check the right for the bottom-up quantification's stored program and facility, never the ids in the request body.
  * The search endpoint (`GET /api/bottomUpQuantifications`) returns only the bottom-up quantifications of the programs and facilities the user holds a BUQ right for, including the facilities under the user's supervisory nodes. MANAGE_BUQ and service tokens still see all of them.
  * Approve, reject and final approve require the right through a role at the supervisory node the bottom-up quantification currently sits at, for its program, as the approval lists already did. A right at a parent node no longer approves out of turn.
  * The approval statistics, approval lists, supervised geographic zones and cost calculation require the right for the requested program.
  * Final approve checks every given bottom-up quantification before approving any.
  * Roles that worked only because of the missing scope now get HTTP 403. Check BUQ role assignments (program, home facility, supervisory node) before upgrading. MANAGE_BUQ is unchanged.
  * The API definition now declares the 403 responses, the `/forApproval` endpoint, the `id` query parameter and array response of `/finalApprove`, the rejection body of `/reject`, and the `facility` query parameter of the search endpoint.

Bug fixes:
* [OLMIS-8485](https://openlmis.atlassian.net/browse/OLMIS-8485): The audit logs of bottom-up quantifications, sources of funds, product groups and remarks record every change, and name the acting user's id as its author instead of "unauthenticated user".
  * A bottom-up quantification was recorded only when prepared. Save, submit, authorize, approve, reject, final approve and delete are recorded now. A save shows in `GET /api/bottomUpQuantifications/{id}/auditLog` as a `modifiedDate` change by the user who saved. Line items are left out of the audit snapshots, so recording a change costs the same however many lines a bottom-up quantification has.
  * Creating, updating and deleting a source of funds, deleting a product group, and every change to a remark are recorded. `GET /api/remark/{id}/auditLog` was always empty.
  * Deleting a missing remark returns 404 `buq.error.remark.notFound`.
  * Upgrade step: rows written before this version have no audit snapshot, so deleting one records nothing and its first update shows as a new object. Start the service once with `init-audit-log` added to `spring_profiles_active` to give every existing row its first snapshot.

1.2.1 / 2026-10-16
==================

Bug fixes:
* [OLMIS-8405](https://openlmis.atlassian.net/browse/OLMIS-8405): A service whose health check fails stays registered in Consul. Consul no longer removes it after 10 minutes in the critical state. The service registers only once, at startup, so after a removal nginx answered HTTP 502 for it until the container was restarted, even when the service itself had recovered. The health check keeps running and still reports the critical state.

1.2.0 / 2026-09-28
==================

Improvements:
* [OLMIS-8280](https://openlmis.atlassian.net/browse/OLMIS-8280) Migrated the SonarCloud analysis to Java 21 by running it through the SonarQube scan action instead of the Gradle plugin, and removed the now-unused Gradle sonar plugin and configuration.
* [OLMIS-8280](https://openlmis.atlassian.net/browse/OLMIS-8280) Removed the axios dependency from the Consul registration script, replacing it with the native Node `http` client (no more axios security advisories to track).
* [MW-1471](https://openlmis.atlassian.net/browse/MW-1471): Exposed the Prometheus metrics endpoint at `/actuator/prometheus`.
* Stabilized consul registration and health checks

Bug fixes:
* [OLMIS-8223](https://openlmis.atlassian.net/browse/OLMIS-8223): Fixed apostrophes being dropped from translated messages.

1.1.0 / 2025-11-27
==================

Changes:
* Upgrade PostgreSQL JDBC driver to 42.6.2 for PostgreSQL 14 compatibility

1.0.2 / 2025-03-31
==================

Minor coverage updates and code analysis improvements.

1.0.1 / 2024-10-31
==================

Bug fixes:
* [OLMIS-7995](https://openlmis.atlassian.net/browse/OLMIS-7995): Supervisory node assignment is now required for authorization process

Improvements:
* [OIS-48](https://openlmis.atlassian.net/browse/OIS-48): Update service base images to versions without known vulnerabilities
* [OIS-44](https://openlmis.atlassian.net/browse/OIS-44): Add transifex configuration

1.0.0 / 2024-04-19
==================

Features
* [OLMIS-7838](https://openlmis.atlassian.net/browse/OLMIS-7838): Initial implementation of openlmis-buq
