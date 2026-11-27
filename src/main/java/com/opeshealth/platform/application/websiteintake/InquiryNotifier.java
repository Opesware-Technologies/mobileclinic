package com.opeshealth.platform.application.websiteintake;

/**
 * Tells the sales team about a stored submission. Called AFTER the submission is committed; must return quickly and never throw: delivery happens out of
 * the request path, and a failure only shows in the stored notify_status (the form still answers 202).
 */
public interface InquiryNotifier {
    void dispatch(WebsiteInquiryRepository.Inquiry inquiry);

    /** With the submitter's page language ("en" / "fr"), shown to the team. */
    default void dispatch(WebsiteInquiryRepository.Inquiry inquiry, String language) { dispatch(inquiry); }

    InquiryNotifier NONE = inquiry -> { };
}
