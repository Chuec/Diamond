package dev.galeria.core.model.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSettingsTest {
    @Test fun `ida y vuelta conserva todo`() {
        val s = AppSettings(theme = ThemeSettings(mode = ThemeMode.OLED), activeProfileId = "cine")
        assertEquals(s, SettingsJson.decode(SettingsJson.encode(s)))
    }

    @Test fun `claves desconocidas y faltantes usan valores por defecto`() {
        val s = SettingsJson.decode("""{"futuro":1,"player":{"doubleTapSeconds":15}}""")
        assertEquals(15, s.player.doubleTapSeconds)
        assertEquals(AppSettings().export, s.export)
    }

    @Test fun `perfil inexistente cae en el primero`() {
        assertEquals("clasica", AppSettings(activeProfileId = "no-existe").activeProfile.id)
    }

    @Test fun `guardar edita o añade`() {
        val s = AppSettings().saveProfile(UiProfile("cine", "Mi cine", gridColumns = 99)).saveProfile(UiProfile("x", "  ", accent = "rojo"))
        assertEquals(listOf("clasica", "cine", "compacto", "x"), s.profiles.map { it.id })
        assertEquals(UiProfile.MAX_COLUMNS, s.profiles[1].gridColumns)
        assertEquals("Sin nombre" to UiProfile.BRAND, s.profiles[3].name to s.profiles[3].accent)
    }

    @Test fun `borrar el perfil activo activa el primero`() {
        val s = AppSettings(activeProfileId = "x").saveProfile(UiProfile("x", "X")).deleteProfile("x")
        assertEquals("clasica", s.activeProfileId)
        assertEquals(3, s.profiles.size)
    }

    @Test fun `los perfiles de fabrica no se borran pero se restablecen`() {
        val edited = AppSettings().saveProfile(UiProfile("cine", "Otro"))
        assertEquals(edited, edited.deleteProfile("cine"))
        assertEquals(AppSettings(), edited.resetProfile("cine"))
    }

    @Test fun `al actualizar se estrena el morado pero se respeta lo elegido`() {
        val old = """{"schemaVersion":1,"theme":{"mode":"SYSTEM"},"profiles":[{"id":"clasica","name":"Galería Clásica","accent":"#9C27B0","gridColumns":4},{"id":"x","name":"X","accent":"#9C27B0"}]}"""
        val s = SettingsJson.decode(old)
        assertEquals(ThemeMode.DARK, s.theme.mode)
        assertEquals(UiProfile("clasica", "Diamond", UiProfile.BRAND, 4), s.profiles[0])
        assertEquals("#9C27B0", s.profiles[1].accent)
        val chosen = SettingsJson.decode("""{"schemaVersion":1,"theme":{"mode":"LIGHT"},"profiles":[{"id":"clasica","name":"Mía","accent":"#1565C0"}]}""")
        assertEquals(ThemeMode.LIGHT, chosen.theme.mode)
        assertEquals("Mía" to "#1565C0", chosen.profiles[0].name to chosen.profiles[0].accent)
        // Quien vuelva a elegir «Sistema» lo conserva al reiniciar.
        val again = s.copy(theme = s.theme.copy(mode = ThemeMode.SYSTEM))
        assertEquals(again, SettingsJson.decode(SettingsJson.encode(again)))
    }

    @Test fun `el ejemplo documentado se puede leer`() {
        val s = SettingsJson.decode(java.io.File("../../docs/settings.example.json").readText())
        assertEquals("cine", s.activeProfile.id)
        assertEquals("#FFEB3B", s.player.subtitles.textColor)
    }

    @Test fun `el salto nuevo es de 5 s y se conserva el que ya estuviera guardado`() {
        assertEquals(5, AppSettings().player.doubleTapSeconds)
        val saved = SettingsJson.decode("""{"schemaVersion":2,"player":{"doubleTapSeconds":10}}""")
        assertEquals(10, saved.player.doubleTapSeconds)
        assertEquals(true, saved.player.autoplayNext)
        val off = saved.copy(player = saved.player.copy(autoplayNext = false))
        assertEquals(off, SettingsJson.decode(SettingsJson.encode(off)))
    }
}
