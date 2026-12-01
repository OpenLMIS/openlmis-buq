# Demo Data for OpenLMIS BUQ Service

This folder holds demo data for the BUQ service. The demo data is used by developers, QA staff,
and is automatically loaded into some environments for demo and testing purposes. It is not for use
in production environments.

Each .csv file contains demo data that corresponds to one database table. `TestDataInitializer`
loads them in foreign-key order when the `demo-data` profile is active.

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

The orderable, program and facility ids are those of the referencedata demo data.
