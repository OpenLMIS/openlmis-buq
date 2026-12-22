/*
 * This program is part of the OpenLMIS logistics management information system platform software.
 * Copyright © 2017 VillageReach
 *
 * This program is free software: you can redistribute it and/or modify it under the terms
 * of the GNU Affero General Public License as published by the Free Software Foundation, either
 * version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Affero General Public License for more details. You should have received a copy of
 * the GNU Affero General Public License along with this program. If not, see
 * http://www.gnu.org/licenses.  For additional information contact info@OpenLMIS.org.
 */

package org.openlmis.buq;

import java.io.IOException;
import org.openlmis.buq.util.Resource2Db;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("demo-data & !test-run")
@Order(5)
public class TestDataInitializer implements CommandLineRunner {

  private static final XLogger XLOGGER = XLoggerFactory.getXLogger(TestDataInitializer.class);
  private static final String DEMO_DATA_PATH = "classpath:db/demo-data/";

  @Value(value = DEMO_DATA_PATH + "buq.source_of_fund.csv")
  private Resource sourceOfFundResource;

  @Value(value = DEMO_DATA_PATH + "buq.population_segments.csv")
  private Resource populationSegmentResource;

  @Value(value = DEMO_DATA_PATH + "buq.forecasting_settings.csv")
  private Resource forecastingSettingResource;

  @Value(value = DEMO_DATA_PATH + "buq.supply_ratios.csv")
  private Resource supplyRatioResource;

  @Value(value = DEMO_DATA_PATH + "buq.forecasts.csv")
  private Resource forecastResource;

  @Value(value = DEMO_DATA_PATH + "buq.forecast_line_items.csv")
  private Resource forecastLineItemResource;

  @Value(value = DEMO_DATA_PATH + "buq.forecast_status_changes.csv")
  private Resource forecastStatusChangeResource;

  private Resource2Db loader;

  @Autowired
  public TestDataInitializer(JdbcTemplate template) {
    this(new Resource2Db(template));
  }

  public TestDataInitializer(Resource2Db loader) {
    this.loader = loader;
  }

  /**
   * Initializes test data.
   * @param args command line arguments
   */
  public void run(String... args) throws IOException {
    XLOGGER.entry();

    loader.insertToDbFromCsv("buq.sources_of_funds", sourceOfFundResource);
    loader.insertToDbFromCsv("buq.population_segments", populationSegmentResource);
    loader.insertToDbFromCsv("buq.forecasting_settings", forecastingSettingResource);
    loader.insertToDbFromCsv("buq.supply_ratios", supplyRatioResource);
    loader.insertToDbFromCsv("buq.forecasts", forecastResource);
    loader.insertToDbFromCsv("buq.forecast_line_items", forecastLineItemResource);
    loader.insertToDbFromCsv("buq.forecast_status_changes", forecastStatusChangeResource);

    XLOGGER.exit();
  }

}
