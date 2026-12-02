package uy.gero.marealocal

import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Prueba real contra Deezer/iTunes: COVER_TEST=1 ./gradlew :local:testReleaseUnitTest */
class CoverSearchTest {
    @Test fun buscaTapas() {
        if (System.getenv("COVER_TEST") == null) return
        runBlocking {
            listOf(
                Triple("Canserbero", "Querer Quererme", "Muerte"),
                Triple("Tussiwarriors", "Willy Tonka", "Willy Tonka"),
                Triple("Eminem", "Rap God", "The Marshall Mathers LP2"),
                Triple("Los Diozes", "DIABLA", "HOTEL MALIGNO"),
                Triple("Artista Inventado Qwerty", "Tema que no existe zzqx", "Nada"),
            ).forEach { (a, t, al) ->
                val r = CoverSearch.find(a, t, al)
                println("RESULT $a - $t: " + when (r) { is CoverSearch.Result.Found -> "OK ${r.source} ${r.bytes.size} bytes"; else -> r.toString() })
            }
        }
    }
}
