package com.kivojenko.spring.forge.example.model.phrase;

import com.kivojenko.spring.forge.jpa.contract.SharedValueResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Example;
import org.springframework.stereotype.Component;

/** Finds a phrase by its text, or by its Estonian translation when only that is given. */
@Component
@RequiredArgsConstructor
public class PhraseResolver implements SharedValueResolver<Phrase> {
  private final PhraseForgeRepository repository;

  @Override
  public Phrase resolve(Phrase value) {
    if (value.getText() == null) {
      return value.getEstonian() == null
          ? null
          : repository.findAll(Example.of(value)).stream().findFirst().orElse(null);
    }
    return repository.findById(value.getText()).orElseGet(() -> repository.save(value));
  }
}
