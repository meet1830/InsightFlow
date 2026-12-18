package com.meetmehta.insightflow.analytics.internal;

import com.meetmehta.insightflow.analytics.api.SourceHealth;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

@Service
class ReaderHealth implements SourceHealth {
  private final DataSource reader;

  ReaderHealth(@Qualifier("analyticsDataSource") DataSource reader) {
    this.reader = reader;
  }

  @Override
  @PreAuthorize("hasRole('ADMIN')")
  public boolean available() {
    try (var connection = reader.getConnection()) {
      return connection.isValid(2);
    } catch (SQLException unavailable) {
      return false;
    }
  }
}
