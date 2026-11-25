package br.edu.atitus.assistantapi.services;

import br.edu.atitus.assistantapi.dtos.ProductSummary;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Busca simples por palavras, usada no modo degradado (sem Gemini).
 * Compara as palavras da mensagem com nome, categoria, subcategoria e descrição,
 * sem diferenciar maiúsculas, minúsculas e acentos.
 */
public final class KeywordSearch {

    private static final int NAME_WEIGHT = 3;
    private static final int CATEGORY_WEIGHT = 2;
    private static final int DESCRIPTION_WEIGHT = 1;

    private static final Set<String> STOPWORDS = Set.of(
            "que", "quero", "queria", "gostaria", "procuro", "procurando", "busco", "buscando", "preciso",
            "uma", "uns", "umas", "para", "pra", "pro", "com", "sem", "por", "dos", "das", "nos", "nas",
            "num", "numa", "mais", "menos", "muito", "muita", "bem", "algo", "alguma", "algum", "tem",
            "voce", "voces", "tche", "bah", "ola", "oi", "boa", "bom", "dia", "tarde", "noite", "favor",
            "quais", "qual", "esse", "essa", "este", "esta", "isso", "isto", "aqui", "seu", "sua", "meu",
            "minha", "presente", "coisa", "coisas", "produto", "produtos", "ver", "mostrar", "mostra"
    );

    private KeywordSearch() {
    }

    public static List<ProductSummary> search(String message, List<ProductSummary> catalog, int limit) {
        List<String> terms = terms(message);
        if (terms.isEmpty() || catalog.isEmpty()) {
            return List.of();
        }
        List<Scored> scored = new ArrayList<>();
        for (ProductSummary product : catalog) {
            String name = normalize(product.name());
            String category = normalize(product.categoryName()) + " " + normalize(product.subcategoryName());
            String description = normalize(product.description());
            int score = 0;
            for (String term : terms) {
                if (containsWord(name, term)) {
                    score += NAME_WEIGHT;
                } else if (containsWord(category, term)) {
                    score += CATEGORY_WEIGHT;
                } else if (containsWord(description, term)) {
                    score += DESCRIPTION_WEIGHT;
                }
            }
            if (score > 0) {
                scored.add(new Scored(product, score));
            }
        }
        return scored.stream()
                .sorted(Comparator.comparingInt(Scored::score).reversed()
                        .thenComparing(item -> normalize(item.product().name())))
                .limit(limit)
                .map(Scored::product)
                .toList();
    }

    static List<String> terms(String message) {
        Set<String> terms = new LinkedHashSet<>();
        for (String word : normalize(message).split(" ")) {
            if (word.length() >= 3 && !STOPWORDS.contains(word)) {
                terms.add(word);
            }
        }
        return List.copyOf(terms);
    }

    /**
     * Procura a palavra no início de uma palavra do texto, aceitando plural simples
     * ("cuias" encontra "cuia" e "cuia" encontra "cuias").
     */
    private static boolean containsWord(String text, String term) {
        String singular = term.length() > 3 && term.endsWith("s") ? term.substring(0, term.length() - 1) : term;
        String padded = " " + text;
        return padded.contains(" " + term) || padded.contains(" " + singular);
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String withoutAccents = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return withoutAccents.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    private record Scored(ProductSummary product, int score) {
    }
}
