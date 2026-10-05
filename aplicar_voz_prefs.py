import re, sys
B = "app/src/main/java/com/dfdx047/lsdelite/"
ok = True

def edit(path, steps):
    global ok
    raw = open(B + path, "rb").read().decode("utf-8", errors="surrogateescape")
    for name, marker, pattern, mode, text in steps:
        if marker in raw:
            print("  já feito:", name); continue
        m = re.search(pattern, raw, re.M)
        if not m:
            print("  NÃO ACHEI a âncora:", name, "em", path); ok = False; continue
        raw = raw[:m.start()] + text + raw[m.start():] if mode == "before" else raw[:m.end()] + text + raw[m.end():]
        print("  ok:", name)
    open(B + path, "wb").write(raw.encode("utf-8", errors="surrogateescape"))

print("PreferencesRepository.kt")
edit("data/repository/PreferencesRepository.kt", [
 ("campo no AppPreferences", "val speechLanguage: String",
  r"^\s*val selectedLanguageTag: String\? = null,\s*$", "after",
  '\n    /** Idioma de voz (microfone e Live): "auto" = idioma do sistema, ou uma tag como "pt-BR". */\n    val speechLanguage: String = "auto",'),
 ("chave", "SPEECH_LANG = ",
  r"^\s*val SELECTED_LANG = stringPreferencesKey\(.*\)\s*$", "after",
  '\n        val SPEECH_LANG = stringPreferencesKey("speech_language")'),
 ("leitura", "speechLanguage = p[Keys.SPEECH_LANG]",
  r"^\s*selectedLanguageTag = p\[Keys\.SELECTED_LANG\],\s*$", "after",
  '\n            speechLanguage = p[Keys.SPEECH_LANG] ?: "auto",'),
 ("setter", "suspend fun setSpeechLanguage",
  r"^\s*suspend fun setSelectedLanguage\(.*\n", "after",
  '    suspend fun setSpeechLanguage(tag: String) = store.edit { it[Keys.SPEECH_LANG] = tag }\n'),
])

print("SettingsViewModel.kt")
edit("viewmodel/SettingsViewModel.kt", [
 ("função setSpeechLanguage", "fun setSpeechLanguage",
  r"^\s*fun setBackgroundGeneration\(.*\n", "after",
  '    fun setSpeechLanguage(tag: String) = viewModelScope.launch {\n'
  '        com.dfdx047.lsdelite.ui.components.SpeechLanguage.set(tag)\n'
  '        prefsRepo.setSpeechLanguage(tag)\n    }\n'),
])

print("LsdEliteApp.kt")
edit("LsdEliteApp.kt", [
 ("import map", "import kotlinx.coroutines.flow.map\n",
  r"^import kotlinx\.coroutines\.launch\s*$", "before",
  'import kotlinx.coroutines.flow.map\n'),
 ("import distinctUntilChanged", "import kotlinx.coroutines.flow.distinctUntilChanged\n",
  r"^import kotlinx\.coroutines\.launch\s*$", "before",
  'import kotlinx.coroutines.flow.distinctUntilChanged\n'),
 ("coleta do idioma de voz", "SpeechLanguage.set(it)",
  r"^\s*container\.appScope\.launch \{ RemoteCatalog\.refresh\(", "before",
  '        // Idioma de voz (microfone/Live): mantém o valor em memória em dia com o DataStore.\n'
  '        container.appScope.launch {\n'
  '            container.preferences.preferences\n'
  '                .map { it.speechLanguage }\n'
  '                .distinctUntilChanged()\n'
  '                .collect { com.dfdx047.lsdelite.ui.components.SpeechLanguage.set(it) }\n'
  '        }\n'),
])
print("TUDO CERTO" if ok else "FALTOU ALGO: me mande o aviso acima")
sys.exit(0 if ok else 1)
