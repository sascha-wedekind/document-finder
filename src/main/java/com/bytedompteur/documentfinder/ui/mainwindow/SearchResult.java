package com.bytedompteur.documentfinder.ui.mainwindow;

import com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult.MatchSource;
import javafx.scene.image.ImageView;
import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;

@Value
@AllArgsConstructor
@Slf4j
public class SearchResult {

  String fileOrDirectoryName;
  String directoryName;
  Instant updated;
  ImageView icon;
  boolean directory;
  Path path;
  Set<MatchSource> matchSources;

  public static SearchResult build(com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult hit, ImageView icon) {
    var path = hit.getPath();
    var isDirectory = Files.isDirectory(path);
    return new SearchResult(
            path.getFileName().toString(),
            isDirectory ? "---" : path.getParent().toString(),
            hit.getFileLastUpdated().atZone(ZoneId.systemDefault()).toInstant(),
            icon,
            isDirectory,
            path,
            hit.getMatchSources()
    );
  }

}
