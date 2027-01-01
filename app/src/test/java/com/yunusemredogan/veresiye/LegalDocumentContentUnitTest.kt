package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.ui.app.ROUTE_PRIVACY_POLICY
import com.yunusemredogan.veresiye.ui.app.ROUTE_TERMS_OF_USE
import com.yunusemredogan.veresiye.ui.legal.LegalDocumentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Gizlilik Politikası ve Kullanım Koşulları rotalarının, kaynak eşlemelerinin ve
 * strings.xml içindeki metinlerin kelimesi kelimesine korunduğunu doğrulayan JVM birim testi.
 */
class LegalDocumentContentUnitTest {

    @Test
    fun `legal document routes and metadata are distinct and mapped correctly`() {
        assertEquals("privacy_policy", ROUTE_PRIVACY_POLICY)
        assertEquals("terms_of_use", ROUTE_TERMS_OF_USE)
        assertNotEquals(ROUTE_PRIVACY_POLICY, ROUTE_TERMS_OF_USE)

        assertEquals(ROUTE_PRIVACY_POLICY, LegalDocumentType.PRIVACY_POLICY.route)
        assertEquals(R.string.legal_privacy_policy_title, LegalDocumentType.PRIVACY_POLICY.titleRes)
        assertEquals(R.string.legal_privacy_policy_body, LegalDocumentType.PRIVACY_POLICY.bodyRes)

        assertEquals(ROUTE_TERMS_OF_USE, LegalDocumentType.TERMS_OF_USE.route)
        assertEquals(R.string.legal_terms_of_use_title, LegalDocumentType.TERMS_OF_USE.titleRes)
        assertEquals(R.string.legal_terms_of_use_body, LegalDocumentType.TERMS_OF_USE.bodyRes)
    }

    @Test
    fun `strings xml contains verbatim privacy policy, terms of use, and contact line`() {
        val strings = parseStringsXml()

        val expectedPrivacyPolicy =
            "Veresiye Defteri, geliştirici: denaver0666. İletişim: yunusemredogan494@gmail.com\n\n" +
                "1. Veri toplamıyoruz. Uygulamaya girdiğiniz müşteri adı, telefon, müşteri grubu, hesap türü, isteğe bağlı firma unvanı, vergi dairesi, vergi no / TC kimlik no, borç, tahsilat ve ödeme türü kayıtları yalnızca sizin telefonunuzda şifreli yerel veritabanında durur; özet ve vadesi geçmiş hesaplamalar cihaz içinde yapılır ve isteğe bağlı işletme adı da yalnızca cihazınızdaki yerel ayarlarda saklanır. Bu veriler bize veya üçüncü kişilere gönderilmez.\n" +
                "2. İnternet kullanmıyoruz. Uygulamada internet izni, reklam, analiz aracı, hesap açma ve bulut yedekleme yoktur. Çerez kullanılmaz.\n" +
                "3. PDF ekstreler ve paylaşma. Müşteri ekstresi yalnızca siz istediğinizde cihazınızda oluşturulur, geçici olarak uygulama önbelleğinde tutulur ve siz paylaşmayı veya yazdırmayı seçmedikçe cihazdan çıkmaz. Paylaşma yalnızca Android paylaşım menüsü üzerinden sizin seçtiğiniz uygulamayla gerçekleşir.\n" +
                "4. İzinler. Yalnızca isterseniz vade hatırlatma bildirimi için bildirim izni istenir. Bildirimde müşteri adı, firma bilgisi, özet tutarları veya bakiye yazmaz.\n" +
                "5. Yedekler ve dışa aktarma sizindir. Şifreli yedek ve CSV dosyalarını siz oluşturur, siz saklarsınız. Yedek şifresi uygulamada tutulmaz; unutulursa biz de açamayız. CSV dosyaları (vergi no, firma ve müşteri grubu bilgileri dahil) şifresizdir, dikkatli saklayın.\n" +
                "6. Müşterilerinizin verisi. Defterinize girdiğiniz kişilerin ve firmaların bilgilerinden, 6698 sayılı KVKK kapsamında siz sorumlusunuz. Bu verileri yalnızca gerektiği kadar tutmanızı öneririz.\n" +
                "7. Silme. Uygulamayı kaldırırsanız telefondaki kayıtlar silinir. Yedeğiniz yoksa geri getirilemez.\n" +
                "8. Değişiklik. Politika değişirse uygulama güncellemesinde duyurulur."

        val expectedTermsOfUse =
            "1. Uygulama, kayıtlarınızı tutmanıza yardımcı bir defterdir; resmî muhasebe, fatura veya vergi belgesi yerine geçmez.\n" +
                "2. Yedek almak sizin sorumluluğunuzdadır. Telefon kaybolması, bozulması, unutulan yedek şifresi veya yanlış geri yükleme nedeniyle oluşan veri kaybından geliştirici sorumlu tutulamaz.\n" +
                "3. Hesaplamalar girdiğiniz verilere dayanır. Girdiğiniz bilgilerin doğruluğundan siz sorumlusunuz.\n" +
                "4. Uygulama olduğu gibi sunulur. Yasaların izin verdiği ölçüde, kesintisiz ve hatasız çalışacağı garanti edilmez.\n" +
                "5. Uygulamayı yalnızca kendi verileriniz veya aktarma yetkiniz olan veriler için kullanın.\n" +
                "6. Sorular için: yunusemredogan494@gmail.com"

        assertEquals("Gizlilik Politikası", strings["about_privacy_policy_button"])
        assertEquals("Kullanım Koşulları", strings["about_terms_of_use_button"])
        assertEquals("İletişim: yunusemredogan494@gmail.com", strings["about_contact_line"])
        assertEquals("Gizlilik Politikası", strings["legal_privacy_policy_title"])
        assertEquals("Kullanım Koşulları", strings["legal_terms_of_use_title"])
        assertTrue(strings["legal_last_updated_label"].orEmpty().contains("Son güncelleme"))
        assertTrue(strings["legal_last_updated_label"].orEmpty().contains("%1\$s"))

        val csvCustomersWarning = unescapeAndroidXmlNewlines(strings.getValue("dialog_csv_export_warning_customers_body"))
        assertTrue(csvCustomersWarning.contains("CSV şifresizdir"))
        assertTrue(csvCustomersWarning.contains("vergi no"))
        assertTrue(csvCustomersWarning.contains("müşteri grubu"))

        assertEquals(expectedPrivacyPolicy, unescapeAndroidXmlNewlines(strings.getValue("legal_privacy_policy_body")))
        assertEquals(expectedTermsOfUse, unescapeAndroidXmlNewlines(strings.getValue("legal_terms_of_use_body")))
    }

    private fun parseStringsXml(): Map<String, String> {
        val candidates = listOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml"),
        )
        val xmlFile = candidates.firstOrNull { it.exists() }
            ?: error("strings.xml bulunamadı: ${candidates.map { it.absolutePath }}")

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
            map[name] = node.textContent
        }
        return map
    }

    private fun unescapeAndroidXmlNewlines(raw: String): String =
        raw.replace("\\n", "\n")
}
