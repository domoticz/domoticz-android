package de.duenndns.ssl;

import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What the certificates the user accepted vouch for, without asking again. */
public final class AcceptedCertificates {
    private AcceptedCertificates() {
    }

    /**
     * Whether [chain], which the accepted certificates alone did not pass, is trusted silently all the same: its
     * certificate was accepted itself, or it is only [expired] and was issued by an accepted one.
     */
    public static boolean trustsDespite(X509Certificate[] chain, KeyStore accepted, boolean expired) {
        try {
            if (accepted.getCertificateAlias(chain[0]) != null) return true;
            return expired && vouchesFor(chain, accepted);
        } catch (KeyStoreException e) {
            return false;
        }
    }

    /**
     * Whether an accepted certificate stands behind [chain]: its certificate itself, one which may sign others and
     * signed it, directly or through the chain, or an earlier self-signed certificate of the same key and subject which
     * it renews. The platform does not ask this of a trust anchor.
     */
    public static boolean vouchesFor(X509Certificate[] chain, KeyStore accepted) {
        try {
            if (accepted.getCertificateAlias(chain[0]) != null) return true;
            List<X509Certificate> kept = new ArrayList<>();
            for (String alias : Collections.list(accepted.aliases())) {
                Certificate certificate = accepted.getCertificate(alias);
                if (certificate instanceof X509Certificate) kept.add((X509Certificate) certificate);
            }
            if (renews(chain[0], kept)) return true;
            X509Certificate current = chain[0];
            // as many steps as the chain has, so that a circle ends
            for (int step = 0; step < chain.length; step++) {
                if (issuer(current, kept) != null) return true;
                current = issuer(current, Arrays.asList(chain));
                if (current == null) return false;
            }
            return false;
        } catch (KeyStoreException e) {
            return false;
        }
    }

    /**
     * Self-signed, within its validity dates, and with the key and subject of an accepted certificate: only the holder
     * of the accepted key can have made it.
     */
    private static boolean renews(X509Certificate certificate, List<X509Certificate> accepted) {
        if (!certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal())) return false;
        try {
            certificate.checkValidity();
            certificate.verify(certificate.getPublicKey());
        } catch (GeneralSecurityException e) {
            return false;
        }
        for (X509Certificate kept : accepted) {
            if (kept.getSubjectX500Principal().equals(certificate.getSubjectX500Principal())
                    && Arrays.equals(kept.getPublicKey().getEncoded(), certificate.getPublicKey().getEncoded()))
                return true;
        }
        return false;
    }

    /** The one of [candidates] which signed [certificate] and may sign others. */
    private static X509Certificate issuer(X509Certificate certificate, List<X509Certificate> candidates) {
        for (X509Certificate candidate : candidates) {
            if (candidate.equals(certificate) || !maySign(candidate)
                    || !candidate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal()))
                continue;
            try {
                certificate.verify(candidate.getPublicKey());
                return candidate;
            } catch (GeneralSecurityException ignored) {
                // same name, another key
            }
        }
        return null;
    }

    /** An authority, or a self-signed root of version 1, which has no way to say that it is one. */
    private static boolean maySign(X509Certificate certificate) {
        if (certificate.getBasicConstraints() >= 0) return true;
        if (certificate.getVersion() != 1
                || !certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal()))
            return false;
        try {
            certificate.verify(certificate.getPublicKey());
            return true;
        } catch (GeneralSecurityException e) {
            return false;
        }
    }
}
