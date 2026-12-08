package de.unihamburg.daibetes.api.project.training.federated;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlowerRunCertificatesTest {

    private static Object parse(String pem) throws Exception {
        try (PEMParser parser = new PEMParser(new StringReader(pem))) {
            return parser.readObject();
        }
    }

    private static X509Certificate certificate(String pem) throws Exception {
        return new JcaX509CertificateConverter().getCertificate((X509CertificateHolder) parse(pem));
    }

    @Test
    void theLeafIsSignedByTheCaAndCoversTheSuperlinkHostAndLoopback() throws Exception {
        FlowerRunCertificates.Material material = FlowerRunCertificates.generate("flower.platform.example:9300");
        X509Certificate ca = certificate(material.caCertificate());
        X509Certificate leaf = certificate(material.superlinkCertificate());

        ca.verify(ca.getPublicKey());
        leaf.verify(ca.getPublicKey());
        assertEquals(ca.getSubjectX500Principal(), leaf.getIssuerX500Principal());
        assertTrue(ca.getBasicConstraints() >= 0, "the CA is a CA");
        assertEquals(-1, leaf.getBasicConstraints(), "the leaf is no CA");
        assertTrue(leaf.getExtendedKeyUsage().contains("1.3.6.1.5.5.7.3.1"), "the leaf is a server certificate");
        Set<String> sans = leaf.getSubjectAlternativeNames().stream()
                .map(name -> (String) name.get(1)).collect(Collectors.toSet());
        assertEquals(Set.of("flower.platform.example", "127.0.0.1", "localhost"), sans);
        ca.checkValidity(new Date());
        leaf.checkValidity(new Date());
    }

    @Test
    void theKeyBelongsToTheLeaf() throws Exception {
        FlowerRunCertificates.Material material = FlowerRunCertificates.generate("host.docker.internal:9300");
        assertTrue(material.superlinkPrivateKey().startsWith("-----BEGIN PRIVATE KEY-----"));
        PrivateKey key = new JcaPEMKeyConverter().getPrivateKey((PrivateKeyInfo) parse(material.superlinkPrivateKey()));
        X509Certificate leaf = certificate(material.superlinkCertificate());

        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(key);
        signer.update(new byte[]{1, 2, 3});
        byte[] signature = signer.sign();
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(leaf.getPublicKey());
        verifier.update(new byte[]{1, 2, 3});
        assertTrue(verifier.verify(signature));
    }

    @Test
    void everyRunGetsADifferentCa() throws Exception {
        String first = FlowerRunCertificates.generate("a:1").caCertificate();
        String second = FlowerRunCertificates.generate("a:1").caCertificate();

        assertNotEquals(certificate(first).getPublicKey(), certificate(second).getPublicKey());
    }

    @Test
    void anIpAddressBecomesAnIpSan() throws Exception {
        X509Certificate leaf = certificate(FlowerRunCertificates.generate("10.0.0.5:9300").superlinkCertificate());

        List<Integer> types = leaf.getSubjectAlternativeNames().stream()
                .filter(name -> "10.0.0.5".equals(name.get(1)))
                .map(name -> (Integer) name.get(0)).toList();
        assertEquals(List.of(7), types, "GeneralName.iPAddress");
    }

    @Test
    void hostOfStripsThePort() {
        assertEquals("host.docker.internal", FlowerRunCertificates.hostOf("host.docker.internal:9300"));
        assertEquals("flower.example", FlowerRunCertificates.hostOf("flower.example"));
        assertEquals("::1", FlowerRunCertificates.hostOf("[::1]:9300"));
        assertEquals("::1", FlowerRunCertificates.hostOf("::1"));
    }
}
