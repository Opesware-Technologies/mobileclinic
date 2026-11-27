package com.opeshealth.platform.infrastructure.mail;

import static com.opeshealth.platform.infrastructure.mail.EmailHtml.*;

import com.opeshealth.platform.application.mail.WelcomeMailer.Welcome;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository.Inquiry;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Every application e-mail, rendered into the one branded layout ({@link EmailHtml}) with a plain-text alternative (docs/EMAILS.md). Bilingual EN/FR.
 * User-supplied values are escaped in the HTML (EmailHtml helpers) and appear in a subject only where the existing internal-notice format already put them
 * (the acknowledgement subject carries nothing user-supplied but the reference code). Never a password or a token.
 */
public final class EmailTemplates {
    /** A rendered message. {@code language} is "en" or "fr". */
    public record Rendered(String subject, String html, String text, String language) {}

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private final String baseUrl;

    /** @param baseUrl public site, e.g. https://medicabria.com (no trailing slash); images are {@code <base>/email/logo.png} and {@code seal.png}. */
    public EmailTemplates(String baseUrl) {
        String b = baseUrl == null || baseUrl.isBlank() ? "https://medicabria.com" : baseUrl.strip();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (!b.matches("^https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[A-Za-z0-9._~/-]*)?$")) throw new IllegalArgumentException("opes.mail.public-base-url must be an http(s) URL");
        this.baseUrl = b;
    }

    public String baseUrl() { return baseUrl; }

    public static String language(String raw) {
        return raw != null && raw.strip().toLowerCase(java.util.Locale.ROOT).startsWith("fr") ? "fr" : "en";
    }

    private static String t(String lang, String en, String fr) { return "fr".equals(lang) ? fr : en; }

    static String kindLabel(String kind, String lang) {
        return switch (kind) {
            case "cloud_saas" -> t(lang, "Cloud SaaS consultation", "Consultation Cloud SaaS");
            case "on_premise_perpetual" -> t(lang, "On-premise licence proposal", "Proposition de licence sur site");
            case "custom_enterprise" -> t(lang, "Custom build scoping", "Cadrage d’un développement sur mesure");
            case "signup_request" -> t(lang, "Facility sign-up (90-day free trial)", "Inscription d’un établissement (essai gratuit de 90 jours)");
            default -> t(lang, "General inquiry", "Demande générale");
        };
    }

    // ---- 1. submitter acknowledgement ------------------------------------------------------------------------------------------------------------

    public Rendered acknowledgement(Inquiry i, String language) {
        String lang = language(language);
        boolean trial = "signup_request".equals(i.kind());
        String kind = kindLabel(i.kind(), lang);
        String subject = t(lang, "Medicabria: we received your request (" + i.referenceCode() + ")", "Medicabria : nous avons bien reçu votre demande (" + i.referenceCode() + ")");
        List<String> next = trial
                ? List.of(t(lang, "We check your facility details and set up your Medicabria workspace.", "Nous vérifions les informations de votre établissement et préparons votre espace Medicabria."),
                          t(lang, "Within 1 business day we send the administrator's sign-in details to this address.", "Sous 1 jour ouvré, nous envoyons les informations de connexion de l’administrateur à cette adresse."),
                          t(lang, "Your 90-day free trial starts when you first sign in. No payment is needed to start.", "Votre essai gratuit de 90 jours commence à votre première connexion. Aucun paiement n’est requis pour commencer."))
                : List.of(t(lang, "A member of our team reviews your request.", "Un membre de notre équipe étudie votre demande."),
                          t(lang, "We reply within 1 business day, by e-mail or WhatsApp.", "Nous vous répondons sous 1 jour ouvré, par e-mail ou WhatsApp."),
                          t(lang, "Keep your reference code: quote it if you contact us.", "Conservez votre référence : indiquez-la si vous nous contactez."));
        String orgLabel = trial ? t(lang, "Facility", "Établissement") : t(lang, "Organisation", "Organisation");

        StringBuilder b = new StringBuilder();
        b.append(h1(t(lang, "We received your request", "Nous avons bien reçu votre demande")));
        b.append(p(t(lang, "Hello " + i.fullName() + ",", "Bonjour " + i.fullName() + ",")));
        b.append(p(t(lang, "Thank you for contacting Medicabria. Your request has been recorded and our team has been notified.",
                "Merci d’avoir contacté Medicabria. Votre demande est enregistrée et notre équipe a été prévenue.")));
        b.append(reference(t(lang, "Your reference", "Votre référence"), i.referenceCode()));
        b.append(facts(List.of(new String[] {t(lang, "Request", "Demande"), kind}, new String[] {orgLabel, i.organization()})));
        b.append(h2(t(lang, "What happens next", "La suite")));
        b.append(steps(next));
        b.append(secondaryButton(t(lang, "Chat with us on WhatsApp", "Écrivez-nous sur WhatsApp"), WHATSAPP_URL));
        if (!trial) {
            b.append(divider());
            b.append(p(t(lang, "Want to see Medicabria in your facility now? Start a free trial: no card, no installation.",
                    "Envie d’essayer Medicabria dès maintenant ? Lancez un essai gratuit : sans carte, sans installation.")));
            b.append(primaryButton(t(lang, "Start your 90-day free trial", "Commencer l’essai gratuit de 90 jours"), baseUrl + "/signup"));
        }
        if (!"fr".equals(lang)) b.append(muted("Vous préférez le français ? Répondez simplement à cet e-mail en français : notre équipe vous répondra en français."));
        String why = t(lang, "You received this e-mail because this address was entered on a form at " + host() + ". If it was not you, you can ignore it.",
                "Vous recevez cet e-mail car cette adresse a été saisie dans un formulaire sur " + host() + ". Si ce n’est pas vous, ignorez-le.");
        String html = layout(lang, subject, t(lang, "Reference " + i.referenceCode() + ": we reply within 1 business day.", "Référence " + i.referenceCode() + " : nous répondons sous 1 jour ouvré."),
                b.toString(), why, baseUrl);

        StringBuilder x = new StringBuilder();
        x.append(t(lang, "We received your request", "Nous avons bien reçu votre demande")).append("\n\n");
        x.append(t(lang, "Hello " + i.fullName() + ",", "Bonjour " + i.fullName() + ",")).append("\n\n");
        x.append(t(lang, "Thank you for contacting Medicabria. Your request has been recorded and our team has been notified.",
                "Merci d’avoir contacté Medicabria. Votre demande est enregistrée et notre équipe a été prévenue.")).append("\n\n");
        x.append(t(lang, "Your reference: ", "Votre référence : ")).append(i.referenceCode()).append('\n');
        x.append(t(lang, "Request: ", "Demande : ")).append(kind).append('\n');
        x.append(orgLabel).append(t(lang, ": ", " : ")).append(i.organization()).append("\n\n");
        x.append(t(lang, "What happens next", "La suite")).append('\n');
        int n = 1;
        for (String s : next) x.append(n++).append(". ").append(s).append('\n');
        x.append('\n').append(t(lang, "WhatsApp: ", "WhatsApp : ")).append(WHATSAPP_URL).append(" (").append(WHATSAPP_LABEL).append(")\n");
        if (!trial) x.append(t(lang, "Start your 90-day free trial: ", "Commencer l’essai gratuit de 90 jours : ")).append(baseUrl).append("/signup\n");
        if (!"fr".equals(lang)) x.append("\nVous préférez le français ? Répondez simplement à cet e-mail en français : notre équipe vous répondra en français.\n");
        footerText(x, lang, why);
        return new Rendered(subject, html, x.toString(), lang);
    }

    // ---- 2. welcome --------------------------------------------------------------------------------------------------------------------------------

    public Rendered welcome(Welcome w) {
        String lang = language(w.language());
        String facility = w.facilityName() == null || w.facilityName().isBlank() ? t(lang, "your facility", "votre établissement") : w.facilityName();
        String role = w.role() == null || w.role().isBlank() ? t(lang, "Staff member", "Membre du personnel")
                : "admin".equals(w.role()) ? t(lang, "Facility administrator", "Administrateur de l’établissement") : w.role();
        String name = w.fullName() == null || w.fullName().isBlank() ? null : w.fullName();
        String subject = t(lang, "Welcome to Medicabria", "Bienvenue sur Medicabria");
        String login = baseUrl + "/login";
        List<String> first = List.of(
                t(lang, "Sign in at " + host() + "/login with this e-mail address. Your sign-in details come from your administrator or in a separate message: we never send passwords by e-mail.",
                        "Connectez-vous sur " + host() + "/login avec cette adresse e-mail. Vos informations de connexion vous sont remises par votre administrateur ou dans un message séparé : nous n’envoyons jamais de mot de passe par e-mail."),
                t(lang, "Complete your profile (name, phone, professional details).", "Complétez votre profil (nom, téléphone, informations professionnelles)."),
                t(lang, "Set up two-step verification to protect patient data.", "Activez la vérification en deux étapes pour protéger les données des patients."),
                t(lang, "Install the Medicabria mobile app to work on the move, even offline.", "Installez l’application mobile Medicabria pour travailler en mobilité, même hors connexion."));

        StringBuilder b = new StringBuilder();
        b.append(h1(subject));
        b.append(p(name == null ? t(lang, "Hello,", "Bonjour,") : t(lang, "Hello " + name + ",", "Bonjour " + name + ",")));
        b.append(p(isTenantAdmin(w)
                ? t(lang, "Your facility is now set up on Medicabria IHIS and you are its first administrator.", "Votre établissement est maintenant configuré sur Medicabria IHIS et vous en êtes le premier administrateur.")
                : t(lang, "An administrator has created your Medicabria IHIS account.", "Un administrateur a créé votre compte Medicabria IHIS.")));
        b.append(facts(List.of(new String[] {t(lang, "Facility", "Établissement"), facility}, new String[] {t(lang, "Role", "Rôle"), role},
                new String[] {t(lang, "Sign-in e-mail", "E-mail de connexion"), w.email()})));
        b.append(primaryButton(t(lang, "Sign in", "Se connecter"), login));
        b.append(h2(t(lang, "First steps", "Premiers pas")));
        b.append(steps(first));
        b.append(h2(t(lang, "Need help?", "Besoin d’aide ?")));
        b.append(p(t(lang, "Our team answers on WhatsApp and by e-mail at " + CONTACT_EMAIL + ".", "Notre équipe répond sur WhatsApp et par e-mail à " + CONTACT_EMAIL + ".")));
        b.append(secondaryButton(t(lang, "Chat with us on WhatsApp", "Écrivez-nous sur WhatsApp"), WHATSAPP_URL));
        if (!"fr".equals(lang)) b.append(muted("Bienvenue sur Medicabria : votre compte est prêt. Connectez-vous sur " + host() + "/login. Besoin d’aide ? WhatsApp " + WHATSAPP_LABEL + "."));
        String why = t(lang, "You received this e-mail because a Medicabria account was created for this address. Medicabria never asks for your password by e-mail.",
                "Vous recevez cet e-mail car un compte Medicabria a été créé pour cette adresse. Medicabria ne vous demande jamais votre mot de passe par e-mail.");
        String html = layout(lang, subject, t(lang, "Your Medicabria account for " + facility + " is ready.", "Votre compte Medicabria pour " + facility + " est prêt."), b.toString(), why, baseUrl);

        StringBuilder x = new StringBuilder();
        x.append(subject).append("\n\n");
        x.append(name == null ? t(lang, "Hello,", "Bonjour,") : t(lang, "Hello " + name + ",", "Bonjour " + name + ",")).append("\n\n");
        x.append(isTenantAdmin(w)
                ? t(lang, "Your facility is now set up on Medicabria IHIS and you are its first administrator.", "Votre établissement est maintenant configuré sur Medicabria IHIS et vous en êtes le premier administrateur.")
                : t(lang, "An administrator has created your Medicabria IHIS account.", "Un administrateur a créé votre compte Medicabria IHIS.")).append("\n\n");
        x.append(t(lang, "Facility: ", "Établissement : ")).append(facility).append('\n');
        x.append(t(lang, "Role: ", "Rôle : ")).append(role).append('\n');
        x.append(t(lang, "Sign-in e-mail: ", "E-mail de connexion : ")).append(w.email()).append("\n\n");
        x.append(t(lang, "Sign in: ", "Se connecter : ")).append(login).append("\n\n");
        x.append(t(lang, "First steps", "Premiers pas")).append('\n');
        int n = 1;
        for (String s : first) x.append(n++).append(". ").append(s).append('\n');
        x.append('\n').append(t(lang, "Need help? WhatsApp ", "Besoin d’aide ? WhatsApp ")).append(WHATSAPP_LABEL).append(" (").append(WHATSAPP_URL).append("), ").append(CONTACT_EMAIL).append('\n');
        if (!"fr".equals(lang)) x.append("\nBienvenue sur Medicabria : votre compte est prêt. Connectez-vous sur ").append(host()).append("/login. Besoin d’aide ? WhatsApp ").append(WHATSAPP_LABEL).append(".\n");
        footerText(x, lang, why);
        return new Rendered(subject, html, x.toString(), lang);
    }

    private static boolean isTenantAdmin(Welcome w) { return com.opeshealth.platform.application.mail.WelcomeMailer.TENANT_ADMIN.equals(w.kind()); }

    // ---- 3. internal notice to the sales inbox -------------------------------------------------------------------------------------------------

    static String noticeLabel(String kind) {
        return switch (kind) {
            case "cloud_saas" -> "cloud SaaS inquiry";
            case "on_premise_perpetual" -> "on-premise proposal request";
            case "custom_enterprise" -> "custom build scoping request";
            case "signup_request" -> "facility sign-up request";
            default -> "contact inquiry";
        };
    }

    /** Subject format unchanged since PR #389: "[Medicabria] New &lt;label&gt; from &lt;name&gt; (&lt;organisation&gt;)", at most 200 characters. */
    public static String noticeSubject(Inquiry i) {
        String s = "[Medicabria] New " + noticeLabel(i.kind()) + " from " + i.fullName() + " (" + i.organization() + ")";
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    public Rendered internalNotice(Inquiry i, String submitterLanguage) {
        String label = noticeLabel(i.kind());
        boolean signup = "signup_request".equals(i.kind());
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"Received", WHEN.format(i.createdAt())});
        rows.add(new String[] {"Type", i.kind()});
        rows.add(new String[] {"Name", i.fullName()});
        rows.add(new String[] {"E-mail", i.email()});
        rows.add(new String[] {signup ? "Facility" : "Organisation", i.organization()});
        rows.add(new String[] {"Facility type", i.facilityType()});
        rows.add(new String[] {"Language", language(submitterLanguage).toUpperCase(java.util.Locale.ROOT)});
        for (Map.Entry<String, Object> e : i.details().entrySet()) rows.add(new String[] {e.getKey(), String.valueOf(e.getValue())});

        StringBuilder b = new StringBuilder();
        b.append(h1("New " + label));
        b.append(p("A new " + label + " was submitted on the Medicabria website."));
        b.append(reference("Reference", i.referenceCode()));
        b.append(facts(rows));
        if (i.message() != null) { b.append(h2("Message")); b.append(quote(i.message())); }
        String mailto = "mailto:" + i.email() + "?subject=" + URLEncoder.encode("Re: " + i.referenceCode() + " - Medicabria", StandardCharsets.UTF_8).replace("+", "%20");
        b.append(secondaryButton("Reply to " + i.fullName(), mailto));
        b.append(muted("Reply to this e-mail to answer the sender directly. Mark it handled in Platform admin > Registry > Sign-up requests. The sender received an automatic acknowledgement."));
        String why = "Internal notification for the Medicabria team: a form was submitted at " + host() + ".";
        String html = layout("en", noticeSubject(i), "Reference " + i.referenceCode() + " from " + i.fullName(), b.toString(), why, baseUrl);

        StringBuilder x = new StringBuilder();
        x.append("A new ").append(label).append(" was submitted on the Medicabria website.\n\n");
        x.append("Reference: ").append(i.referenceCode()).append('\n');
        x.append("Received: ").append(i.createdAt()).append('\n');
        x.append("Type: ").append(i.kind()).append("\n\n");
        x.append("Name: ").append(i.fullName()).append('\n');
        x.append("E-mail: ").append(i.email()).append('\n');
        x.append(signup ? "Facility: " : "Organisation: ").append(i.organization()).append('\n');
        if (i.facilityType() != null) x.append("Facility type: ").append(i.facilityType()).append('\n');
        x.append("Language: ").append(language(submitterLanguage).toUpperCase(java.util.Locale.ROOT)).append('\n');
        for (Map.Entry<String, Object> e : i.details().entrySet()) x.append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        if (i.message() != null) x.append("\nMessage:\n").append(i.message()).append('\n');
        x.append("\nReply to this e-mail to answer the sender directly. Mark it handled in Platform admin > Registry > Sign-up requests.\n");
        return new Rendered(noticeSubject(i), html, x.toString(), "en");
    }

    // ---- shared ------------------------------------------------------------------------------------------------------------------------------------

    private String host() { return baseUrl.replaceFirst("^https?://", ""); }

    private void footerText(StringBuilder x, String lang, String why) {
        x.append("\n--\nMedicabria IHIS · ").append(t(lang, "Developed by Opes Health Systems", "Développé par Opes Health Systems")).append('\n');
        x.append(CONTACT_EMAIL).append(" · WhatsApp ").append(WHATSAPP_LABEL).append(" · ").append(baseUrl).append('\n');
        x.append(why).append('\n');
    }
}
