package com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in;

import lombok.Builder;
import lombok.Singular;
import lombok.Value;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Set;

@Value
@Builder
public class SearchResult {

  public enum MatchSource { PATH, CONTENT }

  Path path;
  LocalDateTime fileCreated;
  LocalDateTime fileLastUpdated;
  @Singular Set<MatchSource> matchSources;

}
