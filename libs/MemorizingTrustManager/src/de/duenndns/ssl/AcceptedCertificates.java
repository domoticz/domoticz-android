package de.duenndns.ssl;

import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
     * signed it, directly or through the chain, or an earlier self-signed certificate of the same key, subject and
     * alternative names which it renews. A self-signed [chain] passes only as itself or as such a renewal, also when
     * the earlier one may sign others. The platform does not ask this of a trust anchor.
     *
     * An accepted self-signed certificate which has a second entry under its {@link #serverOwnAlias} was accepted as a
     * server's own: it passes as itself and as its renewal, and signs for no other, also when it says it may (openssl's
     * default). The limit: what was accepted before this was noted, and names no alternative, cannot be told from an
     * authority, and still acts as one.
     */
    public static boolean vouchesFor(X509Certificate[] chain, KeyStore accepted) {
        try {
            if (accepted.getCertificateAlias(chain[0]) != null) return true;
            List<X509Certificate> kept = new ArrayList<>();
            Set<String> serverOwn = new HashSet<>();
            // as one: a certificate is stored together with its note
            synchronized (accepted) {
                for (String alias : Collections.list(accepted.aliases())) {
                    if (isServerOwnAlias(alias)) {
                        serverOwn.add(alias.substring(SERVER_OWN.length()));
                        continue;
                    }
                    Certificate certificate = accepted.getCertificate(alias);
                    if (certificate instanceof X509Certificate) kept.add((X509Certificate) certificate);
                }
            }
            // the key of a self-signed one is its own: as an "authority" it would pass with any names
            if (isSelfSigned(chain[0])) return renews(chain[0], kept);
            List<X509Certificate> authorities = new ArrayList<>();
            for (X509Certificate certificate : kept) {
                if (!serverOwn.contains(fingerprint(certificate))) authorities.add(certificate);
            }
            X509Certificate current = chain[0];
            // as many steps as the chain has, so that a circle ends
            for (int step = 0; step < chain.length; step++) {
                if (issuer(current, authorities) != null) return true;
                current = issuer(current, Arrays.asList(chain));
                if (current == null) return false;
            }
            return false;
        } catch (KeyStoreException e) {
            return false;
        }
    }

    /** No host name and no subject starts with this. */
    private static final String SERVER_OWN = "own:";

    static String serverOwnAlias(X509Certificate certificate) {
        return SERVER_OWN + fingerprint(certificate);
    }

    static boolean isServerOwnAlias(String alias) {
        return alias.startsWith(SERVER_OWN);
    }

    /** SHA-256 of the certificate in hex; empty when it cannot be had. */
    static String fingerprint(X509Certificate certificate) {
        try {
            StringBuilder text = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded())) {
                text.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
            }
            return text.toString();
        } catch (NoSuchAlgorithmException | java.security.cert.CertificateEncodingException e) {
            return "";
        }
    }

    /**
     * Whether the self-signed [certificate] is within its validity dates and has the key, subject and alternative names
     * of an accepted self-signed certificate: only the holder of the accepted key can have made it, and it names no
     * other host.
     */
    private static boolean renews(X509Certificate certificate, List<X509Certificate> accepted) {
        try {
            certificate.checkValidity();
        } catch (GeneralSecurityException e) {
            return false;
        }
        List<String> names = alternativeNames(certificate);
        if (names == null) return false;
        for (X509Certificate kept : accepted) {
            if (kept.getSubjectX500Principal().equals(certificate.getSubjectX500Principal())
                    && Arrays.equals(kept.getPublicKey().getEncoded(), certificate.getPublicKey().getEncoded())
                    && isSelfSigned(kept) && names.equals(alternativeNames(kept)))
                return true;
        }
        return false;
    }

    static boolean isSelfSigned(X509Certificate certificate) {
        if (!certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal())) return false;
        try {
            certificate.verify(certificate.getPublicKey());
            return true;
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    /** The subject alternative names in a fixed order; empty without any, null when they cannot be read. */
    private static List<String> alternativeNames(X509Certificate certificate) {
        try {
            Collection<List<?>> names = certificate.getSubjectAlternativeNames();
            // some parsers give null, and not an exception, for names which they cannot read
            if (names == null) {
                return certificate.getExtensionValue("2.5.29.17") == null ? new ArrayList<>() : null;
            }
            List<String> result = new ArrayList<>();
            for (List<?> name : names) result.add(Arrays.deepToString(name.toArray()));
            Collections.sort(result);
            return result;
        } catch (CertificateParsingException e) {
            return null;
        }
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
        return certificate.getVersion() == 1 && isSelfSigned(certificate);
    }
}
