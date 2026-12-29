package com.bytedompteur.documentfinder.fulltextsearchengine.core;

import com.bytedompteur.documentfinder.fulltextsearchengine.adapter.in.SearchResult.MatchSource;
import lombok.extern.slf4j.Slf4j;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.ReaderUtil;
import org.apache.lucene.search.*;

import java.io.IOException;
import java.util.*;

import static com.bytedompteur.documentfinder.fulltextsearchengine.core.IndexRepository.*;

/** Identifies the text fields that contributed to each of the returned hits. */
@Slf4j
final class MatchSources {

    private final IndexSearcher searcher;
    private final Map<Integer, Set<MatchSource>> sources = new HashMap<>();

    private MatchSources(IndexSearcher searcher) {
        this.searcher = searcher;
    }

    static Map<Integer, Set<MatchSource>> forHits(IndexSearcher searcher, Query query, ScoreDoc[] hits) {
        if (query instanceof MatchAllDocsQuery || hits.length == 0) {
            return Map.of();
        }
        var matches = new MatchSources(searcher);
        // Lucene iterators only advance. Leave the date-sorted results untouched.
        var ids = Arrays.stream(hits).map(hit -> hit.doc).sorted().toList();
        try {
            matches.collect(query, ids);
            return matches.sources;
        } catch (IOException e) {
            log.warn("Could not determine matching fields", e);
            return Map.of();
        }
    }

    private void collect(Query query, List<Integer> ids) throws IOException {
        if (ids.isEmpty()) {
            return;
        }
        if (query instanceof BoostQuery boost) {
            collect(boost.getQuery(), ids);
        } else if (query instanceof BooleanQuery group) {
            for (var clause : group) {
                if (!clause.isProhibited()) {
                    // Every hit matched required clauses. Optional branches can match different subsets.
                    collect(clause.query(), clause.isRequired() ? ids : matchingIds(clause.query(), ids));
                }
            }
        } else {
            collectFields(query, ids);
        }
    }

    private void collectFields(Query query, List<Integer> ids) {
        query.visit(new QueryVisitor() {
            @Override
            public boolean acceptField(String field) {
                switch (field) {
                    case PATH_FIELD_NAME -> addSource(ids, MatchSource.PATH);
                    case PAYLOAD_FIELD_NAME_GERMAN, PAYLOAD_FIELD_NAME_ENGLISH -> addSource(ids, MatchSource.CONTENT);
                }
                return false; // Only the field name is needed, not the individual terms.
            }
        });
    }

    private void addSource(List<Integer> ids, MatchSource source) {
        for (var id : ids) {
            sources.computeIfAbsent(id, _ -> EnumSet.noneOf(MatchSource.class)).add(source);
        }
    }

    // Inspect each clause once per segment. Calling Weight.matches per hit would expand wildcards repeatedly.
    private List<Integer> matchingIds(Query query, List<Integer> ids) throws IOException {
        var weight = searcher.createWeight(searcher.rewrite(query), ScoreMode.COMPLETE_NO_SCORES, 1f);
        var leaves = searcher.getIndexReader().leaves();
        var result = new ArrayList<Integer>();
        LeafReaderContext current = null;
        var docs = DocIdSetIterator.empty();
        for (var id : ids) {
            var leaf = leaves.get(ReaderUtil.subIndex(id, leaves));
            if (leaf != current) {
                current = leaf;
                var scorer = weight.scorer(leaf);
                docs = scorer == null ? DocIdSetIterator.empty() : scorer.iterator();
            }
            int target = id - leaf.docBase;
            if (docs.docID() < target) {
                docs.advance(target);
            }
            if (docs.docID() == target) {
                result.add(id);
            }
        }
        return result;
    }
}
