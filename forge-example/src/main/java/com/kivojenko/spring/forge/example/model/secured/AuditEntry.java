package com.kivojenko.spring.forge.example.model.secured;

import com.kivojenko.spring.forge.annotation.WithRestController;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/** Fully restricted and read-only: only admins (or auditors) can read, and nobody can write over REST. */
@Getter
@Setter
@ToString
@RequiredArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "audit_entries")
@WithRestController(readOnly = true, access = "hasAnyRole('ADMIN', 'AUDITOR')")
public class AuditEntry {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private String message;
}
