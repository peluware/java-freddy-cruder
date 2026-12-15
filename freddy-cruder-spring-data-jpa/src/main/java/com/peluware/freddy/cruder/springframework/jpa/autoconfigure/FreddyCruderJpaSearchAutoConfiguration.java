package com.peluware.freddy.cruder.springframework.jpa.autoconfigure;

import com.peluware.freddy.cruder.jpa.DefaultSearchQueryPredicateBuilder;
import com.peluware.freddy.cruder.jpa.OmniQueryPredicateAdapter;
import com.peluware.freddy.cruder.jpa.OmniSearchPredicateAdapter;
import com.peluware.freddy.cruder.jpa.QueryPredicateBuilder;
import com.peluware.freddy.cruder.jpa.SearchPredicateBuilder;
import com.peluware.freddy.cruder.jpa.SearchQueryPredicateBuilder;
import com.peluware.freddy.cruder.springframework.jpa.JpaSearchEngine;
import com.peluware.omnisearch.jpa.DefaultJpaQueryPredicateBuilder;
import com.peluware.omnisearch.jpa.DefaultJpaSearchPredicateBuilder;
import com.peluware.omnisearch.jpa.JpaOmniSearch;
import com.peluware.omnisearch.jpa.JpaQueryPredicateBuilder;
import com.peluware.omnisearch.jpa.JpaSearchPredicateBuilder;
import jakarta.persistence.EntityManager;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@AutoConfiguration
@ConditionalOnClass({EntityManager.class})
public class FreddyCruderJpaSearchAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(JpaOmniSearch.class)
    static class OmniSearchConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public JpaSearchPredicateBuilder jpaSearchPredicateBuilder() {
            return new DefaultJpaSearchPredicateBuilder();
        }

        @Bean
        @ConditionalOnMissingBean
        public JpaQueryPredicateBuilder jpaQueryPredicateBuilder() {
            return new DefaultJpaQueryPredicateBuilder();
        }

        @Bean
        @ConditionalOnMissingBean
        public JpaOmniSearch jpaOmniSearch(EntityManager entityManager, JpaSearchPredicateBuilder jpaSearchPredicateBuilder, JpaQueryPredicateBuilder jpaQueryPredicateBuilder) {
            return new JpaOmniSearch(entityManager, jpaSearchPredicateBuilder, jpaQueryPredicateBuilder);
        }

        @Bean
        @ConditionalOnMissingBean
        public SearchPredicateBuilder searchPredicateBuilder(JpaSearchPredicateBuilder jpaSearchPredicateBuilder) {
            return new OmniSearchPredicateAdapter(jpaSearchPredicateBuilder);
        }

        @Bean
        @ConditionalOnMissingBean
        public QueryPredicateBuilder queryPredicateBuilder(JpaQueryPredicateBuilder jpaQueryPredicateBuilder) {
            return new OmniQueryPredicateAdapter(jpaQueryPredicateBuilder);
        }

    }

    @Bean
    @ConditionalOnMissingBean
    public SearchQueryPredicateBuilder searchQueryPredicateBuilder(SearchPredicateBuilder searchPredicateBuilder, QueryPredicateBuilder queryPredicateBuilder) {
        return new DefaultSearchQueryPredicateBuilder(searchPredicateBuilder, queryPredicateBuilder);
    }

    @Bean
    @ConditionalOnMissingBean(JpaSearchEngine.class)
    JpaSearchEngine jpaSearchRepositoryEngine(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder) {
        return new JpaSearchEngine(entityManager, searchQueryPredicateBuilder);
    }
}
