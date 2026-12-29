package com.bytedompteur.documentfinder.ui.mainwindow;

import com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult.MatchSource;
import de.jensd.fx.glyphs.materialicons.MaterialIconView;
import javafx.scene.Node;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(ApplicationExtension.class)
class TwoLineTableCellTest {

  private TwoLineTableCell sut;

  @Start
  void start(Stage stage) {
    sut = new TwoLineTableCell();
  }

  @Test
  void updateItem_showsBothIcons_whenPathAndContentsMatch(FxRobot robot) {
    // Arrange
    var item = result(MatchSource.PATH, MatchSource.CONTENT);

    // Act
    robot.interact(() -> sut.updateItem(item, false));

    // Assert
    assertThat(visibleIcons()).containsExactlyInAnyOrder("LABEL", "SUBJECT");
    assertThat(sut.getAccessibleText()).contains("report.txt", "file name", "file contents");
  }

  @Test
  void updateItem_clearsPreviousIndicators_whenCellIsReused(FxRobot robot) {
    // Arrange
    robot.interact(() -> sut.updateItem(result(MatchSource.PATH), false));
    assertThat(visibleIcons()).containsExactly("LABEL");

    // Act and assert
    robot.interact(() -> sut.updateItem(result(MatchSource.CONTENT), false));
    assertThat(visibleIcons()).containsExactly("SUBJECT");
    robot.interact(() -> sut.updateItem(result(), false));
    assertThat(visibleIcons()).isEmpty();
    assertThat(sut.getAccessibleText()).doesNotContain("Matched");
    robot.interact(() -> sut.updateItem(null, true));
    assertThat(sut.getGraphic()).isNull();
    assertThat(sut.getAccessibleText()).isNull();
  }

  private List<String> visibleIcons() {
    return sut.getGraphic().lookupAll(".match-icon").stream()
        .filter(Node::isVisible)
        .map(MaterialIconView.class::cast)
        .map(MaterialIconView::getGlyphName)
        .toList();
  }

  private static SearchResult result(MatchSource... sources) {
    var hit = com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult.builder()
        .path(Path.of("files/report.txt"))
        .fileLastUpdated(LocalDateTime.now())
        .matchSources(List.of(sources))
        .build();
    return SearchResult.build(hit, null);
  }
}
