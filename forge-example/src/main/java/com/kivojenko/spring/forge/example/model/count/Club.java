package com.kivojenko.spring.forge.example.model.count;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.jpa.contract.CountOf;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

@Getter
@Setter
@Entity
@Table(name = "clubs")
@WithRestController
public class Club extends Counted {
  @OneToMany(mappedBy = "club")
  @JsonIgnore
  private Set<ClubMember> members = new HashSet<>();

  /** Two members may share a hobby: it is counted once. */
  @CountOf(value = "members.hobbies", cron = "${example.hobbies.cron:-}", lockName = "${example.hobbies.lock:hobbies}")
  private long numberOfHobbies;
}
