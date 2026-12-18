package com.kivojenko.spring.forge.example.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.jpa.contract.StoredCounts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** {@code counts.enabled: false}, as set for an instance that leaves recounting to others. */
@SpringBootTest(properties = {"example.counts.cron=* * * * * *", "springforge.counts.enabled=false"})
public class StoredCountsDisabledTest extends WithPostgres {

  @TestConfiguration
  @EnableScheduling
  static class Scheduling {}

  @Autowired
  StoredCounts counts;

  @AfterEach
  void deleteAll() {
    jdbcTemplate.execute("TRUNCATE clubs, club_members CASCADE");
  }

  @Test
  void recountsOnlyWhenAsked() throws Exception {
    var id = jdbcTemplate.queryForObject(
        "INSERT INTO clubs (name, number_of_members, number_of_hobbies) VALUES ('c', 0, 0) RETURNING id", Long.class);
    jdbcTemplate.update("INSERT INTO club_members (club_id) VALUES (?)", id);

    Thread.sleep(2500);
    assertEquals(0, jdbcTemplate.queryForObject("SELECT number_of_members FROM clubs WHERE id = ?", Integer.class, id),
        "the cron runs every second, but this instance does not recount on it");

    counts.recountAll();
    assertEquals(1, jdbcTemplate.queryForObject("SELECT number_of_members FROM clubs WHERE id = ?", Integer.class, id));
  }
}
