package com.kivojenko.spring.forge.example.repository;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.count.Club;
import com.kivojenko.spring.forge.example.model.count.ClubMember;
import com.kivojenko.spring.forge.example.model.count.Hobby;
import com.kivojenko.spring.forge.example.model.count.Union;
import com.kivojenko.spring.forge.jpa.contract.StoredCounts;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code @CountOf} columns, recounted by {@link StoredCounts}. */
@SpringBootTest
public class StoredCountsTest extends WithPostgres {
  @Autowired StoredCounts counts;
  @Autowired TransactionTemplate tx;
  @Autowired EntityManagerFactory emf;
  @PersistenceContext EntityManager em;

  private Long full;
  private Long empty;
  private Long union;

  @BeforeEach
  void seed() {
    tx.executeWithoutResult(status -> {
      var chess = hobby("chess");
      var golf = hobby("golf");
      var club = new Club();
      em.persist(club);
      var other = new Club();
      other.setNumberOfMembers(7);
      em.persist(other);
      var first = member(club, chess, golf);
      member(club, chess);
      var workers = new Union();
      workers.getMembers().add(first);
      em.persist(workers);
      full = club.getId();
      empty = other.getId();
      union = workers.getId();
    });
  }

  private Hobby hobby(String name) {
    var hobby = new Hobby();
    hobby.setName(name);
    em.persist(hobby);
    return hobby;
  }

  private ClubMember member(Club club, Hobby... hobbies) {
    var member = new ClubMember();
    member.setClub(club);
    member.getHobbies().addAll(List.of(hobbies));
    em.persist(member);
    return member;
  }

  @AfterEach
  void deleteAll() {
    jdbcTemplate.execute("TRUNCATE clubs, unions, club_members, hobbies CASCADE");
  }

  private Map<String, Object> club(Long id) {
    return jdbcTemplate.queryForMap("SELECT number_of_members, number_of_hobbies FROM clubs WHERE id = ?", id);
  }

  @Test
  void countsAssociationsAndPathsOfTheType() {
    counts.recount(Club.class);

    assertEquals(Map.of("number_of_members", 2, "number_of_hobbies", 2L), club(full));
    assertEquals(Map.of("number_of_members", 0, "number_of_hobbies", 0L), club(empty));
    assertEquals(null, jdbcTemplate.queryForObject("SELECT number_of_members FROM unions", Integer.class));
  }

  @Test
  void recountAllReachesEveryEntityOfAMappedSuperclass() {
    counts.recountAll();

    assertEquals(2, club(full).get("number_of_members"));
    assertEquals(1, jdbcTemplate.queryForObject("SELECT number_of_members FROM unions WHERE id = ?", Integer.class, union));
  }

  @Test
  void numbersThatAreRightAreNotWritten() {
    counts.recount(Club.class);
    var statistics = emf.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();

    counts.recount(Club.class);

    assertEquals(2, statistics.getPrepareStatementCount(), "one query per count and no update");
  }

  @Test
  void recountsOneEntityInsideTheCurrentTransaction() {
    tx.executeWithoutResult(status -> {
      var club = em.find(Club.class, full);
      member(club);

      counts.recount(Club.class, full);

      assertEquals(3, club.getNumberOfMembers());
      club.setName("changed after the recount");
    });

    assertEquals(3, club(full).get("number_of_members"));
    assertEquals(7, club(empty).get("number_of_members"));
  }

  @Test
  void clientsCannotSetOrResetANumber() throws Exception {
    counts.recount(Club.class);

    for (var request : List.of(put("/clubs/{id}", full), patch("/clubs/{id}", full))) {
      mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"n\", \"numberOfMembers\": 99}"))
          .andExpect(status().is2xxSuccessful())
          .andExpect(jsonPath("$.numberOfMembers").value(2))
          .andExpect(jsonPath("$.numberOfHobbies").value(2));
      assertEquals(Map.of("number_of_members", 2, "number_of_hobbies", 2L), club(full));
    }
  }
}
