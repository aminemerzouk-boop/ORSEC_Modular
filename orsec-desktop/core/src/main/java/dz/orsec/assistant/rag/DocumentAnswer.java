package dz.orsec.assistant.rag;

import java.util.List;

/** Backend provenance is retained as metadata, never treated as operational authority. */
public record DocumentAnswer(String answer, List<Source> sources, String retrievalMethod,
                             String requestedFiche, String reviewStatus, String answerMethod,
                             List<String> citationRefs, String citationStatus) {
    public DocumentAnswer {
        sources = List.copyOf(sources);
        citationRefs = List.copyOf(citationRefs);
    }

    public record Source(String ref, Double score, String kind, String section,
                         String excerpt, String reviewStatus, String retrieval) { }

    public boolean noEvidence() { return "no_retrieved_evidence".equals(answerMethod); }
}
