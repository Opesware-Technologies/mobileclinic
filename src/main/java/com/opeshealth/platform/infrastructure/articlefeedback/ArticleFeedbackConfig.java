package com.opeshealth.platform.infrastructure.articlefeedback;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackService;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Wires public article feedback (V60720). Set opes.article-feedback.hash-salt (OPES_ARTICLE_FEEDBACK_HASH_SALT) per environment: it keys the reader hash, so
 * changing it lets every reader rate each article once more. The limits are per hour (reads: per minute) and per application instance.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ArticleFeedbackConfig {
    @Bean
    ArticleFeedbackService articleFeedbackService(JdbcTemplate jdbc, PlatformTransactionManager transactions, TenantScopedTransactions tx, AuditRecorder audit, Clock clock,
                                                  @Value("${opes.article-feedback.hash-salt:medicabria-article-feedback-dev-salt-change-me}") String salt,
                                                  @Value("${opes.article-feedback.comments-per-reader-per-hour:5}") int commentsPerReader,
                                                  @Value("${opes.article-feedback.comments-per-address-per-hour:10}") int commentsPerAddress,
                                                  @Value("${opes.article-feedback.comments-global-per-hour:300}") int commentsGlobal,
                                                  @Value("${opes.article-feedback.ratings-per-reader-per-hour:20}") int ratingsPerReader,
                                                  @Value("${opes.article-feedback.ratings-per-address-per-hour:60}") int ratingsPerAddress,
                                                  @Value("${opes.article-feedback.ratings-global-per-hour:3000}") int ratingsGlobal,
                                                  @Value("${opes.article-feedback.reads-per-address-per-minute:120}") int reads) {
        return new ArticleFeedbackService(new JdbcArticleFeedbackRepository(jdbc, transactions), tx, audit, clock, salt,
                new ArticleFeedbackService.Limits(commentsPerReader, commentsPerAddress, commentsGlobal, ratingsPerReader, ratingsPerAddress, ratingsGlobal, reads));
    }
}
