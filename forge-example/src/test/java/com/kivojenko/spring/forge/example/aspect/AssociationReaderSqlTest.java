package com.kivojenko.spring.forge.example.aspect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.hook.Item;
import com.kivojenko.spring.forge.example.model.hook.ItemForgeService;
import com.kivojenko.spring.forge.example.model.hook.SubItem;
import com.kivojenko.spring.forge.example.model.view.Views;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** PostgreSQL takes seconds to plan a {@code distinct} over the columns of a wide graph, so none may be sent. */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
    + "com.kivojenko.spring.forge.example.aspect.AssociationReaderSqlTest$Recorder")
class AssociationReaderSqlTest extends WithPostgres {

  public static class Recorder implements StatementInspector {
    static final List<String> SQL = new CopyOnWriteArrayList<>();

    @Override
    public String inspect(String sql) {
      SQL.add(sql.toLowerCase(Locale.ROOT));
      return sql;
    }
  }

  @Autowired
  private ItemForgeService itemService;

  @Test
  void readsEachRowOnceWithoutDistinct() {
    var item = itemService.create(Item.builder().name("Wide Item").price(5.0).build());
    itemService.addNewSubItem(item.getId(), SubItem.builder().name("First").build());
    itemService.addNewSubItem(item.getId(), SubItem.builder().name("Second").build());
    Recorder.SQL.clear();

    var subItems = itemService.readAssociation(item.getId(), "subItems", Views.Summary.class);

    assertEquals(2, subItems.size());
    assertTrue(Recorder.SQL.size() > 1, "the owner and its rows are read");
    assertFalse(Recorder.SQL.stream().anyMatch(sql -> sql.contains("distinct")), () -> String.join("\n", Recorder.SQL));
  }
}
