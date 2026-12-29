package com.bytedompteur.documentfinder.fulltextsearchengine.core;

import com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult;
import com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult.MatchSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.document.Field.Store;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.Term;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import jakarta.inject.Inject;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

@RequiredArgsConstructor(onConstructor = @__(@Inject))
@Slf4j
public class IndexRepository {

    public static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    public static final int MAX_RESULT_LIMIT = 150;
    public static final int MAX_RESULT_LIMIT_LAST_UPDATED = 20;
    public static final String PAYLOAD_FIELD_NAME_GERMAN = "payload_german";
    public static final String PAYLOAD_FIELD_NAME_ENGLISH = "payload_english";
    public static final String PATH_FIELD_NAME = "path";
    public static final String UPDATED_FIELD_NAME = "updated";
    public static final String CREATED_FIELD_NAME = "created";
    public static final String CREATED_DISPLAY_FIELD_NAME = "createdDisplay";
    public static final String UPDATED_DISPLAY_FIELD_NAME = "updatedDisplay";
    public static final Set<String> FIELDS_TO_LOAD_FROM_INDEX = Set.of(
        PATH_FIELD_NAME,
        CREATED_DISPLAY_FIELD_NAME,
        UPDATED_DISPLAY_FIELD_NAME
    );
    public static final Pattern NUMERIC = Pattern.compile("^[0-9]{1}[0-9,.]*$");
    public static final int MINIMUM_LENGTH_FOR_SEARCH = 3;

    private final IndexWriter indexWriter;
    private final IndexSearcherFactory indexSearcherFactory;

    public void save(FileRecord value) throws IOException {
        var pathString = value.path().toString();
        var idField = new StringField("id", pathString, Store.NO);
        var pathField = new TextField(PATH_FIELD_NAME, pathString, Store.YES);

        var locale = value.locale();
        TextField payloadFieldGerman;
        TextField payloadFieldEnglish;
        if (locale.equals(Locale.GERMAN)) {
            payloadFieldGerman = new TextField(PAYLOAD_FIELD_NAME_GERMAN, value.payloadReader());
            payloadFieldEnglish = new TextField(PAYLOAD_FIELD_NAME_ENGLISH, StringReader.nullReader());
        } else {
            payloadFieldGerman = new TextField(PAYLOAD_FIELD_NAME_GERMAN, StringReader.nullReader());
            payloadFieldEnglish = new TextField(PAYLOAD_FIELD_NAME_ENGLISH, value.payloadReader());
        }

        var createdField = new NumericDocValuesField(
            CREATED_FIELD_NAME,
            toLuceneDate(value.created())
        );
        var createdDisplayField = new StringField(
            CREATED_DISPLAY_FIELD_NAME,
            DATE_FORMATTER.format(value.created().atZone(ZoneId.systemDefault())),
            Store.YES
        );
        var updatedField = new NumericDocValuesField(
            UPDATED_FIELD_NAME,
            toLuceneDate(value.updated())
        );
        var updatedRangeField = new LongPoint(
            UPDATED_FIELD_NAME,
            toLuceneDate(value.updated())
        );
        var updatedDisplayField = new StringField(
            UPDATED_DISPLAY_FIELD_NAME,
            DATE_FORMATTER.format(value.updated().atZone(ZoneId.systemDefault())),
            Store.YES
        );

        Document document = new Document();
        document.add(idField);
        document.add(pathField);
        document.add(payloadFieldGerman);
        document.add(payloadFieldEnglish);
        document.add(createdField);
        document.add(createdDisplayField);
        document.add(updatedField);
        document.add(updatedRangeField);
        document.add(updatedDisplayField);

        log.debug("Adding entry for '{}'", pathString);
        var idTerm = new Term("id", pathString);
        indexWriter.deleteDocuments(idTerm);
        indexWriter.addDocument(document);
        indexWriter.commit();
        indexWriter.flush();
        log.debug("Entry for '{}' added", pathString);
    }

    private static Long toLuceneDate(Instant instant) {
        return Long.parseLong(DateTools.dateToString(Date.from(instant), DateTools.Resolution.SECOND));
    }


    public Flux<SearchResult> findByFileNameOrContent(CharSequence searchText, LocalDate updatedFrom, LocalDate updatedTo) {
        Flux<SearchResult> result = Flux.empty();
        var hasSearchText = isNotBlank(searchText) && (searchText.length() >= MINIMUM_LENGTH_FOR_SEARCH || NUMERIC.matcher(searchText).matches());
        var hasDateRange = updatedFrom != null || updatedTo != null;
        if (hasSearchText || hasDateRange) {
            try {
                var searchTextString = searchText == null ? "" : searchText.toString();
                Query query = createQuery(hasSearchText ? searchTextString : null, updatedFrom, updatedTo);
                result = executeSearch(query, MAX_RESULT_LIMIT);
            } catch (ParseException e) {
                // IGNORE - this error will be thrown search text could not be parsed by lucene.
                log.debug("Failed to search for search text '{}'", searchText, e);
            } catch (IOException e) {
                log.error("Failed to search for '{}'", searchText, e);
            }
        }
        return result;
    }

    private void closeReader(IndexSearcher indexSearcher) {
        try {
            indexSearcher.getIndexReader().close();
        } catch (IOException e) {
            log.error("While closing index reader", e);
        }
    }

    public Flux<SearchResult> findLastUpdated() {
        Flux<SearchResult> result = Flux.empty();
        try {
            result = executeSearch(new MatchAllDocsQuery(), MAX_RESULT_LIMIT_LAST_UPDATED);
        } catch (IOException e) {
            log.error("Failed to search for last updated files", e);
        }
        return result;
    }

    private Flux<SearchResult> executeSearch(
        Query query,
        int maxResultLimit
    ) throws IOException {
        var sortFieldUpdated = new SortField(UPDATED_FIELD_NAME, SortField.Type.LONG, true);
        var sortFieldCreate = new SortField(CREATED_FIELD_NAME, SortField.Type.LONG, true);
        var indexSearcher = indexSearcherFactory.build();
        var docs = indexSearcher.search(query, maxResultLimit, new Sort(sortFieldUpdated, sortFieldCreate));
        var sources = MatchSources.forHits(indexSearcher, query, docs.scoreDocs);
        return createSearchResultFlux(indexSearcher, docs.scoreDocs, sources)
            .doOnComplete(() -> closeReader(indexSearcher))
            .doOnCancel(() -> closeReader(indexSearcher));
    }

    private Query createQuery(String searchText, LocalDate updatedFrom, LocalDate updatedTo) throws ParseException {
        var builder = new BooleanQuery.Builder();
        if (isNotBlank(searchText)) {
            builder.add(createQueryFromParseSearchText(searchText), BooleanClause.Occur.MUST);
        }
        if (updatedFrom != null || updatedTo != null) {
            builder.add(LongPoint.newRangeQuery(UPDATED_FIELD_NAME, toLowerLuceneBound(updatedFrom), toUpperLuceneBound(updatedTo)), BooleanClause.Occur.MUST);
        }
        return builder.build();
    }

    private Query createQueryFromParseSearchText(String searchText) throws ParseException {
        Query query;
        var parser = new MultiFieldQueryParser(new String[]{PATH_FIELD_NAME, PAYLOAD_FIELD_NAME_GERMAN, PAYLOAD_FIELD_NAME_ENGLISH}, new StandardAnalyzer());
        parser.setDefaultOperator(QueryParser.Operator.AND);
        parser.setAllowLeadingWildcard(true);
        query = parser.parse(searchText);
        return query;
    }

    private static long toLowerLuceneBound(LocalDate date) {
        return date == null ? Long.MIN_VALUE : toLuceneDate(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static long toUpperLuceneBound(LocalDate date) {
        return date == null ? Long.MAX_VALUE : toLuceneDate(date.atTime(LocalTime.MAX).atZone(ZoneId.systemDefault()).toInstant());
    }

    protected Flux<SearchResult> createSearchResultFlux(
        IndexSearcher indexSearcher, ScoreDoc[] scoreDocs, Map<Integer, Set<MatchSource>> sources
    ) {
        return Mono
            .justOrEmpty(scoreDocs)
            .flatMapMany(Flux::fromArray)
            .mapNotNull(hit -> loadDocumentFromIndexSearcher(indexSearcher, hit.doc)
                .map(document -> toSearchResult(document, sources.getOrDefault(hit.doc, Set.of())))
                .orElse(null));
    }

    private SearchResult toSearchResult(Document it, Set<MatchSource> sources) {
        var path = Optional
            .ofNullable(it.get(PATH_FIELD_NAME))
            .map(Path::of)
            .orElse(null);

        var created = Optional
            .ofNullable(it.get(CREATED_DISPLAY_FIELD_NAME))
            .map(DATE_FORMATTER::parse)
            .map(LocalDateTime::from)
            .orElse(null);

        var updated = Optional
            .ofNullable(it.get(UPDATED_DISPLAY_FIELD_NAME))
            .map(DATE_FORMATTER::parse)
            .map(LocalDateTime::from)
            .orElse(null);

        return SearchResult
            .builder()
            .path(path)
            .fileCreated(created)
            .fileLastUpdated(updated)
            .matchSources(sources)
            .build();
    }

    protected Optional<Document> loadDocumentFromIndexSearcher(IndexSearcher indexSearcher, int documentId) {
        Optional<Document> document = Optional.empty();
        try {
            document = Optional.ofNullable(indexSearcher.storedFields().document(documentId, FIELDS_TO_LOAD_FROM_INDEX));
        } catch (IOException e) {
            log.error("Could not load document with id {} from index searcher", documentId, e);
        }
        return document;
    }


    public void delete(Path path) throws IOException {
        log.debug("Deleting '{}' from index", path);
        var idTerm = new Term("id", path.toString());
        indexWriter.deleteDocuments(idTerm);
        log.debug("'{}' from index deleted", path);
    }

    public int count() {
        return indexWriter.getDocStats().numDocs;
    }

    public void commit() {
        try {
            indexWriter.commit();
            log.debug("Changes committed");
        } catch (IOException e) {
            log.error("Failed to commit", e);
        }
    }

    public void clear() {
        try {
            log.info("Clearing index");
            indexWriter.deleteAll();
            indexWriter.commit();
            log.info("Index cleared");
        } catch (IOException e) {
            log.error("Failed to clear index", e);
        }
    }
}
