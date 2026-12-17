package com.meetmehta.insightflow.analytics.internal;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.meetmehta.insightflow.analytics.api.SchemaCatalog;
import com.meetmehta.insightflow.analytics.api.SchemaCatalog.*;
import java.sql.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class PostgresDiscoveryIT {
  @Autowired MockMvc mvc;
  @Autowired SchemaService service;
  @Autowired SchemaCatalog catalog;

  @Test
  @WithMockUser(roles = "ANALYST")
  void plannerSeesOnlyApprovedMetadata() {
    var tables = catalog.forPlanning().tables();
    assertThat(tables)
        .extracting(Table::name)
        .containsExactlyInAnyOrder(
            "orders",
            "order_items",
            "customers",
            "products",
            "categories",
            "regions",
            "returns",
            "payments");
    var columns = tables.stream().flatMap(t -> t.columns().stream()).toList();
    assertThat(columns).hasSize(29).allMatch(c -> !c.description().isBlank());
    assertThat(columns).filteredOn(Column::primaryKey).hasSize(8);
    assertThat(columns).filteredOn(Column::unique).hasSize(10);
    assertThat(columns).filteredOn(c -> c.references() != null).hasSize(7);
    assertThat(columns)
        .filteredOn("name", "shipping_region_id")
        .extracting(Column::references)
        .containsExactly("regions.id");
    assertThat(columns)
        .filteredOn(Column::nullable)
        .extracting(Column::name)
        .containsExactly("settled_at");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void missingDescriptionAndChangedJoinPreventPublication() throws Exception {
    try (var owner =
            DriverManager.getConnection(
                System.getenv("ANALYTICS_URL"), "postgres", System.getenv("DISCOVERY_TEST_OWNER"));
        var setup = owner.createStatement()) {
      setup.execute("COMMENT ON COLUMN analytics.orders.status IS NULL");
      assertThatThrownBy(service::refresh).isInstanceOf(Unavailable.class);
      setup.execute("COMMENT ON COLUMN analytics.orders.status IS 'Completed or cancelled'");
      service.refresh();

      setup.execute(
          "ALTER TABLE analytics.orders DROP CONSTRAINT orders_customer_id_fkey, "
              + "ADD CONSTRAINT unexpected_join FOREIGN KEY (customer_id) REFERENCES analytics.regions(id) NOT VALID");
      assertThatThrownBy(service::refresh).isInstanceOf(Unavailable.class);
      setup.execute(
          "ALTER TABLE analytics.orders DROP CONSTRAINT unexpected_join, "
              + "ADD FOREIGN KEY (customer_id) REFERENCES analytics.customers(id)");
      service.refresh();
    }
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void refreshDetectsChangesAndFailsClosedOnRevocation() throws Exception {
    var url = System.getenv("ANALYTICS_URL");
    try (var owner =
            DriverManager.getConnection(url, "postgres", System.getenv("DISCOVERY_TEST_OWNER"));
        var reader =
            DriverManager.getConnection(
                url, "analytics_reader", System.getenv("ANALYTICS_PASSWORD"));
        var setup = owner.createStatement();
        var query = reader.createStatement()) {
      query.execute("SELECT id FROM analytics.customers");
      setup.execute("ALTER TABLE analytics.customers ADD COLUMN private_note text");
      for (String sql :
          java.util.List.of(
              "SELECT private_note FROM analytics.customers",
              "UPDATE analytics.customers SET segment='x'",
              "CREATE TABLE analytics.extra(id int)")) {
        assertThatThrownBy(() -> query.execute(sql))
            .isInstanceOfSatisfying(
                SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
      }
      var first = service.refresh();
      setup.execute("GRANT SELECT(private_note) ON analytics.customers TO analytics_reader");
      assertThat(service.refresh().version()).isEqualTo(first.version());
      setup.execute("COMMENT ON TABLE analytics.orders IS 'Updated orders'");
      assertThat(service.inspect().version()).isEqualTo(first.version());
      String path = "/api/v1/admin/schema";
      mvc.perform(post(path + "/refresh").with(user("admin").roles("ADMIN")).with(csrf()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.version").value(org.hamcrest.Matchers.not(first.version())))
          .andExpect(jsonPath("$.tables.length()").value(8))
          .andExpect(content().string(org.hamcrest.Matchers.containsString("Updated orders")))
          .andExpect(
              content()
                  .string(
                      org.hamcrest.Matchers.not(
                          org.hamcrest.Matchers.containsString("private_note"))));

      setup.execute("REVOKE SELECT(segment) ON analytics.customers FROM analytics_reader");
      mvc.perform(post(path + "/refresh").with(user("admin").roles("ADMIN")).with(csrf()))
          .andExpect(status().isServiceUnavailable());
      mvc.perform(get(path).with(user("admin").roles("ADMIN")))
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
      setup.execute("GRANT SELECT(segment) ON analytics.customers TO analytics_reader");
      mvc.perform(post(path + "/refresh").with(user("admin").roles("ADMIN")).with(csrf()))
          .andExpect(status().isOk());
      mvc.perform(get(path).with(user("admin").roles("ADMIN")))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.version").isNotEmpty());
    }
  }
}
