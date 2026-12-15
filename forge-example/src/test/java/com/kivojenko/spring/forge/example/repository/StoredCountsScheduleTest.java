package com.kivojenko.spring.forge.example.repository;

import com.kivojenko.spring.forge.example.WithPostgres;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The cron of {@code @CountOf} comes from a property here and fires every second. */
@SpringBootTest(properties = "example.counts.cron=* * * * * *")
public class StoredCountsScheduleTest extends WithPostgres {

  @TestConfiguration
  @EnableScheduling
  static class Scheduling {}

  @AfterEach
  void deleteAll() {
    jdbcTemplate.execute("TRUNCATE clubs, club_members CASCADE");
  }

  @Test
  void recountsOnSchedule() throws Exception {
    var id = jdbcTemplate.queryForObject(
        "INSERT INTO clubs (name, number_of_hobbies) VALUES ('c', 5) RETURNING id", Long.class);
    jdbcTemplate.update("INSERT INTO club_members (club_id) VALUES (?)", id);

    Integer members = null;
    for (int i = 0; i < 50 && members == null; i++) {
      Thread.sleep(100);
      members = jdbcTemplate.queryForObject("SELECT number_of_members FROM clubs WHERE id = ?", Integer.class, id);
    }

    assertEquals(1, members);
    assertEquals(5, jdbcTemplate.queryForObject("SELECT number_of_hobbies FROM clubs WHERE id = ?", Integer.class, id),
        "its cron is \"-\"");
  }
}
