package com.meetmehta.insightflow.conversation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class ConversationMigrationTest {
  @Test
  void upgradesStandaloneAnalysisWithoutChangingItsAnswerOrRows() {
    var source =
        new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
    var migrations =
        Flyway.configure()
            .dataSource(source)
            .locations("classpath:db/migration", "classpath:db/h2");
    migrations.target("2").load().migrate();
    var jdbc = new JdbcTemplate(source);
    jdbc.update(
        "insert into conversations(id,issuer,subject,title,created_at) values(41,'issuer','owner','Original question',current_timestamp)");
    String details = "{\"citation\":{\"revision\":1}}";
    jdbc.update(
        "insert into analyses(id,stage,revision,updated_at,details,received) values(41,'COMPLETED',5,current_timestamp,?,1)",
        details);
    jdbc.update(
        "insert into analysis_result_batches(analysis_id,row_number_in_result,payload) values(41,0,'{}')");
    migrations.target("5").load().migrate();
    var result =
        jdbc.queryForMap(
            "select a.id,a.question,a.details,b.payload from analyses a join analysis_result_batches b on a.id=b.analysis_id where a.conversation_id=41 and a.turn_number=1");
    assertThat(result.get("id")).isEqualTo(41L);
    assertThat(result.get("details")).isEqualTo(details);
    assertThat(result.get("question")).isEqualTo("Original question");
    assertThat(result.get("payload")).isEqualTo("{}");
    assertThat(jdbc.queryForObject("select nextval('analysis_ids')", Long.class)).isEqualTo(42L);
  }
}
