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

import static org.mockito.Mockito.inOrder;

import java.io.IOException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.openlmis.buq.util.Resource2Db;
import org.springframework.core.io.Resource;

@RunWith(MockitoJUnitRunner.class)
public class TestDataInitializerTest {

  @Mock
  private Resource sourceOfFundResource;

  @Mock
  private Resource populationSegmentResource;

  @Mock
  private Resource forecastingSettingResource;

  @Mock
  private Resource supplyRatioResource;

  @Mock
  private Resource forecastResource;

  @Mock
  private Resource forecastLineItemResource;

  @Mock
  private Resource forecastStatusChangeResource;

  @Mock
  private Resource2Db loader;

  @InjectMocks
  private TestDataInitializer initializer = new TestDataInitializer(loader);

  @Test
  public void shouldLoadData() throws IOException {
    initializer.run();

    InOrder order = inOrder(loader);
    order.verify(loader).insertToDbFromCsv("buq.sources_of_funds", sourceOfFundResource);
    order.verify(loader).insertToDbFromCsv("buq.population_segments", populationSegmentResource);
    order.verify(loader)
        .insertToDbFromCsv("buq.forecasting_settings", forecastingSettingResource);
    order.verify(loader).insertToDbFromCsv("buq.supply_ratios", supplyRatioResource);
    order.verify(loader).insertToDbFromCsv("buq.forecasts", forecastResource);
    order.verify(loader)
        .insertToDbFromCsv("buq.forecast_line_items", forecastLineItemResource);
    order.verify(loader)
        .insertToDbFromCsv("buq.forecast_status_changes", forecastStatusChangeResource);
  }

}
