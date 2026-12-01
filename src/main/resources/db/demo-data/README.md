# Demo Data for OpenLMIS BUQ Service

This folder holds demo data for the BUQ service. The demo data is used by developers, QA staff,
and is automatically loaded into some environments for demo and testing purposes. It is not for use
in production environments.

Each .csv file contains demo data that corresponds to one database table. `TestDataInitializer`
loads them in foreign-key order when the `demo-data` profile is active and `test-run` is not.

## Files

- `buq.source_of_fund.csv`: three sources of funds.
- `buq.population_segments.csv`: three population segments (CHB1, CHB5, PregnantWomen).
- `buq.forecasting_settings.csv`: forecasting settings for the EPI program
  (`418bdc1d-c303-4bd0-b2d3-d8901150a983`), one per vaccine commodity type: bcg20, measles10, ipv5,
  penta10, pcv10, rota1 and tetanus10. The coverage, wastage and doses for bcg20 and measles10
  are those of the forecasting document's worked example; the other five are illustrative. Every
  setting has a buffer of one month.
- `buq.supply_ratios.csv`: WHO supply ratios for those vaccines: 1.11 auto-disable syringes per
  dose (syringe005ml for bcg20, syringe05ml for the others), 1.11 reconstitution syringes
  (syringe5ml) per vial of bcg20 and measles10, and one safety box per 100 syringes. Rotavirus is
  oral and has none.
- `buq.forecasts.csv`, `buq.forecast_line_items.csv`, `buq.forecast_status_changes.csv`: two
  forecasts at facility N007 (`4774fc63-a0c8-4a29-a01d-5b6b48632175`) for EPI. 2026 is APPROVED:
  prepared, submitted and authorized by vnurse1, approved by divo1 at SN-CUAMBA-DIST. 2027 is a
  DRAFT prepared by vnurse1. They were produced by the forecast endpoints from the settings and
  ratios above, not written by hand, so the line items are what preparing the forecast gives.

The orderable, program, facility and user ids are those of the referencedata demo data.

## Regenerating the forecasts

After a change to the settings, the ratios or the calculation, regenerate the three forecast files
on a stack running this service with demo data, so they keep matching what `prepare` computes:

1. Start from a database without the forecast rows (delete them, or load without the three files).
2. As vnurse1: `POST /api/forecasts/prepare` with N007, EPI, target year 2026 and
   `catchmentPopulation` 25000, then `POST /api/forecasts/{id}/submit` (EPI skips authorization,
   so this also authorizes). As divo1: `POST /api/forecasts/{id}/approve`.
3. As vnurse1: `POST /api/forecasts/prepare` with N007, EPI, target year 2027 and
   `catchmentPopulation` 25600.
4. Export each table with `COPY (SELECT <the CSV's columns, in order> FROM buq.<table>) TO STDOUT
   WITH CSV HEADER`, subtracting one year from the 2026 forecast's `createdDate`, `modifiedDate`
   and its status changes' `occurredDate`, so it reads as approved before its target year.
