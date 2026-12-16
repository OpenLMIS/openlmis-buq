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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.annotation.Resource;
import javax.persistence.EntityManager;
import org.javers.core.Javers;
import org.javers.core.diff.Change;
import org.javers.core.diff.changetype.ValueChange;
import org.javers.core.metamodel.object.CdoSnapshot;
import org.javers.core.metamodel.object.SnapshotType;
import org.javers.repository.jql.QueryBuilder;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.openlmis.buq.builder.BottomUpQuantificationDataBuilder;
import org.openlmis.buq.builder.BottomUpQuantificationFundingDetailsDataBuilder;
import org.openlmis.buq.builder.BottomUpQuantificationLineItemDataBuilder;
import org.openlmis.buq.builder.BottomUpQuantificationSourceOfFundDataBuilder;
import org.openlmis.buq.builder.BottomUpQuantificationStatusChangeDataBuilder;
import org.openlmis.buq.builder.RemarkDataBuilder;
import org.openlmis.buq.builder.SourceOfFundDataBuilder;
import org.openlmis.buq.domain.Remark;
import org.openlmis.buq.domain.buq.BottomUpQuantification;
import org.openlmis.buq.domain.buq.BottomUpQuantificationFundingDetails;
import org.openlmis.buq.domain.buq.BottomUpQuantificationLineItem;
import org.openlmis.buq.domain.sourceoffund.SourceOfFund;
import org.openlmis.buq.dto.remark.RemarkDto;
import org.openlmis.buq.repository.AuditedSaves;
import org.openlmis.buq.repository.buq.BottomUpQuantificationRepository;
import org.openlmis.buq.repository.sourceoffund.SourceOfFundRepository;
import org.openlmis.buq.service.remark.RemarkService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@ActiveProfiles({"test", "test-run"})
@RunWith(SpringRunner.class)
@SpringBootTest
public class AuditTrailIntegrationTest {

  @Resource(name = "javersProvider")
  private Javers javers;

  @Autowired
  private SourceOfFundRepository sourceOfFundRepository;

  @Autowired
  private RemarkService remarkService;

  @Autowired
  private BottomUpQuantificationRepository bottomUpQuantificationRepository;

  @Autowired
  private EntityManager entityManager;

  private static final String BEFORE = "Before";
  private static final String AFTER = "After";

  private final UUID userId = UUID.randomUUID();

  @Before
  public void setUp() {
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(userId, null));
  }

  @After
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void shouldRecordActingUserAsAuthor() {
    SourceOfFund sourceOfFund = AuditedSaves.saveAndAudit(sourceOfFundRepository,
        new SourceOfFundDataBuilder().withName(BEFORE).buildAsNew());
    sourceOfFund.setName(AFTER);
    AuditedSaves.saveAndAudit(sourceOfFundRepository, sourceOfFund);

    ValueChange change = findValueChange(sourceOfFund.getId(), SourceOfFund.class, "name");

    assertThat(change.getRight()).isEqualTo(AFTER);
    assertThat(change.getCommitMetadata().get().getAuthor()).isEqualTo(userId.toString());
  }

  @Test
  public void shouldRecordRemarkUpdate() {
    Remark remark = remarkService.save(
        new RemarkDataBuilder().withDescription(BEFORE).buildAsNew());
    RemarkDto update = RemarkDto.newInstance(remark);
    update.setDescription(AFTER);

    remarkService.update(remark.getId(), update);

    ValueChange change = findValueChange(remark.getId(), Remark.class, "description");
    assertThat(change.getLeft()).isEqualTo(BEFORE);
    assertThat(change.getRight()).isEqualTo(AFTER);
  }

  @Test
  public void shouldRecordTerminalSnapshotOnRemarkDelete() {
    Remark remark = remarkService.save(new RemarkDataBuilder().buildAsNew());

    remarkService.delete(remark.getId());

    assertThat(findLatestSnapshot(remark.getId(), Remark.class).getType())
        .isEqualTo(SnapshotType.TERMINAL);
  }

  @Test
  public void shouldRecordPopulatedBottomUpQuantification() {
    Remark remark = remarkService.save(new RemarkDataBuilder().buildAsNew());
    SourceOfFund source = AuditedSaves.saveAndAudit(sourceOfFundRepository,
        new SourceOfFundDataBuilder().buildAsNew());
    BottomUpQuantification buq = new BottomUpQuantificationDataBuilder().buildAsNew();
    BottomUpQuantificationLineItem remarked = new BottomUpQuantificationLineItemDataBuilder()
        .withBottomUpQuantification(buq).withRemark(remark).withAnnualAdjustedConsumption(100)
        .buildAsNew();
    BottomUpQuantificationLineItem plain = new BottomUpQuantificationLineItemDataBuilder()
        .withBottomUpQuantification(buq).withRemark(null).buildAsNew();
    buq.setBottomUpQuantificationLineItems(new ArrayList<>(Arrays.asList(remarked, plain)));
    BottomUpQuantificationFundingDetails funding =
        new BottomUpQuantificationFundingDetailsDataBuilder().buildAsNew();
    funding.setBottomUpQuantification(buq);
    funding.setSourcesOfFunds(new ArrayList<>(Arrays.asList(
        new BottomUpQuantificationSourceOfFundDataBuilder()
            .withFundingDetails(funding).withSourceOfFund(source).buildAsNew())));
    buq.setFundingDetails(funding);
    buq.getStatusChanges().add(new BottomUpQuantificationStatusChangeDataBuilder()
        .withBottomUpQuantification(buq).buildAsNew());
    bottomUpQuantificationRepository.save(buq);
    bottomUpQuantificationRepository.flush();
    entityManager.clear();

    BottomUpQuantification loaded = bottomUpQuantificationRepository.findById(buq.getId()).get();
    loaded.setTargetYear(2030);
    loaded.getBottomUpQuantificationLineItems().stream()
        .filter(item -> item.getId().equals(remarked.getId()))
        .forEach(item -> item.setAnnualAdjustedConsumption(150));
    bottomUpQuantificationRepository.save(loaded);
    bottomUpQuantificationRepository.flush();

    ValueChange change = findValueChange(buq.getId(), BottomUpQuantification.class, "targetYear");
    assertThat(change.getRight()).isEqualTo(2030);
    assertThat(change.getCommitMetadata().get().getAuthor()).isEqualTo(userId.toString());
    assertThat(javers.findSnapshots(QueryBuilder
        .byInstanceId(remarked.getId(), BottomUpQuantificationLineItem.class).build())).isEmpty();

    bottomUpQuantificationRepository.delete(loaded);
    bottomUpQuantificationRepository.flush();

    assertThat(findLatestSnapshot(buq.getId(), BottomUpQuantification.class).getType())
        .isEqualTo(SnapshotType.TERMINAL);
  }

  private ValueChange findValueChange(UUID id, Class<?> type, String property) {
    List<Change> changes = javers.findChanges(QueryBuilder.byInstanceId(id, type)
        .andProperty(property).build());

    assertThat(changes).hasSize(1).allMatch(change -> change instanceof ValueChange);
    return (ValueChange) changes.get(0);
  }

  private CdoSnapshot findLatestSnapshot(UUID id, Class<?> type) {
    List<CdoSnapshot> snapshots = javers.findSnapshots(QueryBuilder.byInstanceId(id, type)
        .limit(1).build());

    assertThat(snapshots).hasSize(1);
    return snapshots.get(0);
  }

}
