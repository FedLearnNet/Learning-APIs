package de.unihamburg.daibetes.api.project.training.federated;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.openssl.jcajce.JcaPKCS8Generator;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.util.IPAddress;

import java.io.IOException;
import java.io.StringWriter;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The TLS material of one Flower step: a CA of its own, and the SuperLink's leaf certificate signed by it. Generated
 * when the step starts, so every run is TLS - the first one included - and no CA is shared between runs. Clinics get
 * only the CA certificate (their SuperNode's {@code --root-certificates}); the platform's aggregator gets the CA
 * certificate, the leaf and its key. The CA's private key never leaves {@link #generate}: nothing needs it once the
 * leaf is signed.
 * <p>
 * Flower's TLS is one-way (only the SuperLink has a certificate); SuperNodes authenticate separately with their own
 * key pair (SuperNode authentication), which has nothing to do with this CA.
 */
public final class FlowerRunCertificates {

    // Long enough for any training, including retries of the aggregator attempt; the certificates die with the step.
    static final Duration VALIDITY = Duration.ofDays(30);
    // Tolerates a clinic's clock running somewhat behind the platform's.
    static final Duration CLOCK_SKEW = Duration.ofHours(1);
    private static final String CURVE = "secp384r1";
    private static final String SIGNATURE = "SHA256withECDSA";
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * The step's certificates as PEM text.
     *
     * @param caCertificate        what clinics trust
     * @param superlinkCertificate the SuperLink's leaf, signed by the CA
     * @param superlinkPrivateKey  the leaf's key (PKCS#8), for the platform's aggregator only
     */
    public record Material(String caCertificate, String superlinkCertificate, String superlinkPrivateKey) {

        @Override
        public String toString() {
            return "Material[caCertificate, superlinkCertificate, superlinkPrivateKey=***]";
        }
    }

    private FlowerRunCertificates() {
    }

    /**
     * A new CA and a SuperLink leaf whose SANs cover {@code superlinkAddress}'s host (what clinics dial) and loopback
     * (what the aggregator's own Flower CLI and ServerApp dial inside the container).
     *
     * @param superlinkAddress the configured {@code host:port} clinics connect to
     */
    public static Material generate(String superlinkAddress) {
        try {
            Instant now = Instant.now();
            Date notBefore = Date.from(now.minus(CLOCK_SKEW));
            Date notAfter = Date.from(now.plus(VALIDITY));

            KeyPair caKeys = newKeyPair();
            X500Name caName = new X500Name("CN=flower-run-ca");
            JcaX509v3CertificateBuilder ca = new JcaX509v3CertificateBuilder(
                    caName, serial(), notBefore, notAfter, caName, caKeys.getPublic());
            ca.addExtension(Extension.basicConstraints, true, new BasicConstraints(0));
            ca.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
            X509CertificateHolder caCertificate = sign(ca, caKeys.getPrivate());

            Set<String> hosts = leafHosts(superlinkAddress);
            KeyPair leafKeys = newKeyPair();
            JcaX509v3CertificateBuilder leaf = new JcaX509v3CertificateBuilder(
                    caName, serial(), notBefore, notAfter, new X500Name("CN=" + hosts.iterator().next()),
                    leafKeys.getPublic());
            leaf.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            leaf.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
            leaf.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth));
            leaf.addExtension(Extension.subjectAlternativeName, false, subjectAlternativeNames(hosts));
            X509CertificateHolder leafCertificate = sign(leaf, caKeys.getPrivate());

            return new Material(pem(caCertificate), pem(leafCertificate), pem(leafKeys.getPrivate()));
        } catch (GeneralSecurityException | OperatorCreationException | IOException e) {
            throw new IllegalStateException("Could not generate the Flower run's certificates", e);
        }
    }

    /** The superlink address's host first (it becomes the leaf's CN), then loopback. */
    static Set<String> leafHosts(String superlinkAddress) {
        Set<String> hosts = new LinkedHashSet<>();
        if (superlinkAddress != null && !superlinkAddress.isBlank()) {
            hosts.add(hostOf(superlinkAddress.trim()));
        }
        hosts.add("127.0.0.1");
        hosts.add("localhost");
        return hosts;
    }

    // host:port, [v6]:port, or a bare host.
    static String hostOf(String address) {
        if (address.startsWith("[")) {
            int end = address.indexOf(']');
            return end > 0 ? address.substring(1, end) : address;
        }
        int colon = address.lastIndexOf(':');
        return colon > 0 && address.indexOf(':') == colon ? address.substring(0, colon) : address;
    }

    private static GeneralNames subjectAlternativeNames(Set<String> hosts) {
        return new GeneralNames(hosts.stream()
                .map(host -> IPAddress.isValid(host)
                        ? new GeneralName(GeneralName.iPAddress, host)
                        : new GeneralName(GeneralName.dNSName, host))
                .toArray(GeneralName[]::new));
    }

    private static KeyPair newKeyPair() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec(CURVE), RANDOM);
        return generator.generateKeyPair();
    }

    private static BigInteger serial() {
        return new BigInteger(127, RANDOM).add(BigInteger.ONE);
    }

    private static X509CertificateHolder sign(JcaX509v3CertificateBuilder builder, PrivateKey issuerKey)
            throws OperatorCreationException {
        return builder.build(new JcaContentSignerBuilder(SIGNATURE).build(issuerKey));
    }

    private static String pem(Object object) throws IOException {
        StringWriter out = new StringWriter();
        try (JcaPEMWriter writer = new JcaPEMWriter(out)) {
            if (object instanceof PrivateKey key) {
                writer.writeObject(new JcaPKCS8Generator(key, null));
            } else {
                writer.writeObject(object);
            }
        }
        return out.toString();
    }
}
