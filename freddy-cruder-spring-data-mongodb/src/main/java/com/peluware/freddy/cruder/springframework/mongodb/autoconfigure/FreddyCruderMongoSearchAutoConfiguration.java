package com.peluware.freddy.cruder.springframework.mongodb.autoconfigure;

import com.peluware.freddy.cruder.mongodb.DefaultSearchQueryFilterBuilder;
import com.peluware.freddy.cruder.mongodb.OmniQueryFilterAdapter;
import com.peluware.freddy.cruder.mongodb.OmniSearchFilterAdapter;
import com.peluware.freddy.cruder.mongodb.QueryFilterBuilder;
import com.peluware.freddy.cruder.mongodb.SearchFilterBuilder;
import com.peluware.freddy.cruder.mongodb.SearchQueryFilterBuilder;
import com.peluware.freddy.cruder.springframework.mongodb.MongoSearchEngine;
import com.peluware.omnisearch.mongodb.DefaultMongoQueryFilterBuilder;
import com.peluware.omnisearch.mongodb.DefaultMongoSearchFilterBuilder;
import com.peluware.omnisearch.mongodb.MongoOmniSearch;
import com.peluware.omnisearch.mongodb.MongoQueryFilterBuilder;
import com.peluware.omnisearch.mongodb.MongoSearchFilterBuilder;
import com.peluware.omnisearch.mongodb.mapping.SpringDataMongoMappingProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.core.MongoOperations;

@AutoConfiguration
@ConditionalOnClass(MongoOperations.class)
public class FreddyCruderMongoSearchAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MongoSearchFilterBuilder.class)
    static class OmniSearchConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public MongoSearchFilterBuilder mongoSearchFilterBuilder() {
            return new DefaultMongoSearchFilterBuilder();
        }

        @Bean
        @ConditionalOnMissingBean
        public MongoQueryFilterBuilder mongoQueryFilterBuilder() {
            return new DefaultMongoQueryFilterBuilder();
        }

        @Bean
        @ConditionalOnMissingBean
        public MongoOmniSearch mongoOmniSearch(MongoDatabaseFactory mongoDatabaseFactory, MongoSearchFilterBuilder mongoSearchFilterBuilder, MongoQueryFilterBuilder mongoQueryFilterBuilder) {
            var mongoDatabase = mongoDatabaseFactory.getMongoDatabase();
            return new MongoOmniSearch(mongoDatabase, mongoSearchFilterBuilder, mongoQueryFilterBuilder, new SpringDataMongoMappingProvider());
        }

        @Bean
        @ConditionalOnMissingBean
        public SearchFilterBuilder searchFilterBuilder(MongoSearchFilterBuilder mongoSearchFilterBuilder) {
            return new OmniSearchFilterAdapter(mongoSearchFilterBuilder);
        }

        @Bean
        @ConditionalOnMissingBean
        public QueryFilterBuilder queryFilterBuilder(MongoQueryFilterBuilder mongoQueryFilterBuilder) {
            return new OmniQueryFilterAdapter(mongoQueryFilterBuilder);
        }
    }

    @Bean
    @ConditionalOnMissingBean
    public SearchQueryFilterBuilder searchQueryFilterBuilder(SearchFilterBuilder searchFilterBuilder, QueryFilterBuilder queryFilterBuilder) {
        return new DefaultSearchQueryFilterBuilder(searchFilterBuilder, queryFilterBuilder);
    }

    @Bean
    @ConditionalOnMissingBean(MongoSearchEngine.class)
    MongoSearchEngine mongoSearchRepositoryEngine(MongoOperations mongoOperations, SearchQueryFilterBuilder searchQueryFilterBuilder) {
        return new MongoSearchEngine(mongoOperations, searchQueryFilterBuilder);
    }
}
