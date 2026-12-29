package com.bytedompteur.documentfinder.ui.mainwindow;

import com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult.MatchSource;
import de.jensd.fx.glyphs.materialicons.MaterialIcon;
import de.jensd.fx.glyphs.materialicons.MaterialIconView;
import javafx.geometry.Pos;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public class TwoLineTableCell extends TableCell<SearchResult, SearchResult> {

  private final Label filenameLabel = fileLabel("filename-label");
  private final Label directoryLabel = fileLabel("directory-label");
  private final MaterialIconView pathMatch = matchIcon(MaterialIcon.LABEL, "Matched file name or folder");
  private final MaterialIconView contentMatch = matchIcon(MaterialIcon.SUBJECT, "Matched file contents");
  private final HBox row;

  public TwoLineTableCell() {
    getStyleClass().add("two-line-table-cell");
    setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
    var details = new VBox(filenameLabel, directoryLabel);
    details.setMinWidth(0);
    HBox.setHgrow(details, Priority.ALWAYS);
    row = new HBox(6, details, pathMatch, contentMatch);
    row.setAlignment(Pos.CENTER_LEFT);
  }

  private static Label fileLabel(String styleClass) {
    var label = new Label();
    label.getStyleClass().add(styleClass);
    var tooltip = new Tooltip();
    tooltip.textProperty().bind(label.textProperty());
    label.setTooltip(tooltip);
    return label;
  }

  private static MaterialIconView matchIcon(MaterialIcon glyph, String description) {
    var icon = new MaterialIconView(glyph, "16");
    icon.getStyleClass().add("match-icon");
    icon.setAccessibleText(description);
    icon.setPickOnBounds(true);
    Tooltip.install(icon, new Tooltip(description));
    return icon;
  }

  @Override
  protected void updateItem(SearchResult item, boolean empty) {
    super.updateItem(item, empty);
    if (item == null || empty) {
      setGraphic(null);
      setAccessibleText(null);
      return;
    }
    filenameLabel.setText(item.getFileOrDirectoryName());
    directoryLabel.setText(item.getDirectoryName());
    pathMatch.setVisible(item.getMatchSources().contains(MatchSource.PATH));
    contentMatch.setVisible(item.getMatchSources().contains(MatchSource.CONTENT));
    // Align each icon across rows, but reserve no space when browsing by date.
    pathMatch.setManaged(!item.getMatchSources().isEmpty());
    contentMatch.setManaged(!item.getMatchSources().isEmpty());
    setAccessibleText(filenameLabel.getText() + ", " + directoryLabel.getText()
        + (pathMatch.isVisible() ? ", " + pathMatch.getAccessibleText() : "")
        + (contentMatch.isVisible() ? ", " + contentMatch.getAccessibleText() : ""));
    setGraphic(row);
  }
}
