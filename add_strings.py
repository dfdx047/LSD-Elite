#!/usr/bin/env python3
"""Adiciona as strings novas (idioma de voz) nos 10 idiomas. Rode na raiz do projeto: python3 add_strings.py"""
import os, sys
RES = "app/src/main/res"
S = {
 "values": {  # pt-PT (padrão do app)
  "settings_speech": "Voz",
  "settings_speech_language": "Idioma de voz",
  "settings_speech_desc": "Idioma que o microfone e o modo Live reconhecem. Automático usa o idioma do sistema.",
  "speech_language_auto": "Automático (%1$s)",
  "speech_pack_instructions": "Não foi possível reconhecer %1$s. Para baixar o pacote offline: app Google → foto de perfil → Definições → Voz → Reconhecimento de voz offline. Ou escolha outro idioma em Configurações → Idioma de voz.",
  "speech_lang_failed": "Não foi possível reconhecer %1$s. Escolha outro idioma em Configurações → Idioma de voz.",
 },
 "values-en": {
  "settings_speech": "Voice",
  "settings_speech_language": "Voice language",
  "settings_speech_desc": "Language the microphone and Live mode recognize. Automatic uses the system language.",
  "speech_language_auto": "Automatic (%1$s)",
  "speech_pack_instructions": "Could not recognize %1$s. To download the offline pack: Google app → profile picture → Settings → Voice → Offline speech recognition. Or pick another language in Settings → Voice language.",
  "speech_lang_failed": "Could not recognize %1$s. Pick another language in Settings → Voice language.",
 },
 "values-es": {
  "settings_speech": "Voz",
  "settings_speech_language": "Idioma de voz",
  "settings_speech_desc": "Idioma que reconocen el micrófono y el modo Live. Automático usa el idioma del sistema.",
  "speech_language_auto": "Automático (%1$s)",
  "speech_pack_instructions": "No se pudo reconocer %1$s. Para descargar el paquete sin conexión: app Google → foto de perfil → Ajustes → Voz → Reconocimiento de voz sin conexión. O elige otro idioma en Ajustes → Idioma de voz.",
  "speech_lang_failed": "No se pudo reconocer %1$s. Elige otro idioma en Ajustes → Idioma de voz.",
 },
 "values-fr": {
  "settings_speech": "Voix",
  "settings_speech_language": "Langue de la voix",
  "settings_speech_desc": "Langue reconnue par le micro et le mode Live. Automatique utilise la langue du système.",
  "speech_language_auto": "Automatique (%1$s)",
  "speech_pack_instructions": "Impossible de reconnaître %1$s. Pour télécharger le pack hors ligne : app Google → photo de profil → Paramètres → Voix → Reconnaissance vocale hors connexion. Ou choisissez une autre langue dans Réglages → Langue de la voix.",
  "speech_lang_failed": "Impossible de reconnaître %1$s. Choisissez une autre langue dans Réglages → Langue de la voix.",
 },
 "values-de": {
  "settings_speech": "Sprache",
  "settings_speech_language": "Sprache der Spracheingabe",
  "settings_speech_desc": "Sprache, die Mikrofon und Live-Modus erkennen. Automatisch nutzt die Systemsprache.",
  "speech_language_auto": "Automatisch (%1$s)",
  "speech_pack_instructions": "%1$s konnte nicht erkannt werden. Offline-Paket laden: Google-App → Profilbild → Einstellungen → Sprache → Offline-Spracherkennung. Oder wähle eine andere Sprache unter Einstellungen → Sprache der Spracheingabe.",
  "speech_lang_failed": "%1$s konnte nicht erkannt werden. Wähle eine andere Sprache unter Einstellungen → Sprache der Spracheingabe.",
 },
 "values-it": {
  "settings_speech": "Voce",
  "settings_speech_language": "Lingua della voce",
  "settings_speech_desc": "Lingua riconosciuta dal microfono e dalla modalità Live. Automatico usa la lingua del sistema.",
  "speech_language_auto": "Automatico (%1$s)",
  "speech_pack_instructions": "Impossibile riconoscere %1$s. Per scaricare il pacchetto offline: app Google → foto profilo → Impostazioni → Voce → Riconoscimento vocale offline. Oppure scegli un'altra lingua in Impostazioni → Lingua della voce.",
  "speech_lang_failed": "Impossibile riconoscere %1$s. Scegli un'altra lingua in Impostazioni → Lingua della voce.",
 },
 "values-ja": {
  "settings_speech": "音声",
  "settings_speech_language": "音声の言語",
  "settings_speech_desc": "マイクとLiveモードが認識する言語です。自動はシステムの言語を使います。",
  "speech_language_auto": "自動（%1$s）",
  "speech_pack_instructions": "%1$sを認識できませんでした。オフラインパックをダウンロードするには：Googleアプリ → プロフィール写真 → 設定 → 音声 → オフラインの音声認識。または設定 → 音声の言語で別の言語を選んでください。",
  "speech_lang_failed": "%1$sを認識できませんでした。設定 → 音声の言語で別の言語を選んでください。",
 },
 "values-ru": {
  "settings_speech": "Голос",
  "settings_speech_language": "Язык голоса",
  "settings_speech_desc": "Язык, который распознают микрофон и режим Live. Автоматически — язык системы.",
  "speech_language_auto": "Автоматически (%1$s)",
  "speech_pack_instructions": "Не удалось распознать язык: %1$s. Чтобы скачать офлайн-пакет: приложение Google → фото профиля → Настройки → Голос → Офлайн-распознавание речи. Или выберите другой язык в Настройки → Язык голоса.",
  "speech_lang_failed": "Не удалось распознать язык: %1$s. Выберите другой язык в Настройки → Язык голоса.",
 },
 "values-zh": {
  "settings_speech": "语音",
  "settings_speech_language": "语音语言",
  "settings_speech_desc": "麦克风和 Live 模式识别的语言。自动使用系统语言。",
  "speech_language_auto": "自动（%1$s）",
  "speech_pack_instructions": "无法识别 %1$s。下载离线语音包：Google 应用 → 头像 → 设置 → 语音 → 离线语音识别。或在设置 → 语音语言中选择其他语言。",
  "speech_lang_failed": "无法识别 %1$s。请在设置 → 语音语言中选择其他语言。",
 },
 "values-hi": {
  "settings_speech": "आवाज़",
  "settings_speech_language": "आवाज़ की भाषा",
  "settings_speech_desc": "माइक्रोफ़ोन और Live मोड जिस भाषा को पहचानते हैं। ऑटोमैटिक सिस्टम की भाषा इस्तेमाल करता है।",
  "speech_language_auto": "ऑटोमैटिक (%1$s)",
  "speech_pack_instructions": "%1$s पहचानी नहीं जा सकी। ऑफ़लाइन पैक डाउनलोड करने के लिए: Google ऐप → प्रोफ़ाइल फ़ोटो → सेटिंग्स → आवाज़ → ऑफ़लाइन वाक् पहचान। या सेटिंग्स → आवाज़ की भाषा में दूसरी भाषा चुनें।",
  "speech_lang_failed": "%1$s पहचानी नहीं जा सकी। सेटिंग्स → आवाज़ की भाषा में दूसरी भाषा चुनें।",
 },
}
def esc(v):  # apóstrofo precisa de escape no Android
    return v.replace("'", "\\'")
for folder, items in S.items():
    path = os.path.join(RES, folder, "strings.xml")
    if not os.path.exists(path):
        print("FALTA", path); sys.exit(1)
    raw = open(path, "rb").read()          # trabalha em bytes: não altera o resto do arquivo
    if b"settings_speech_language" in raw:
        print("já tem:", path); continue
    block = "".join('    <string name="%s">%s</string>\n' % (k, esc(v)) for k, v in items.items()).encode("utf-8")
    i = raw.rindex(b"</resources>")
    head = raw[:i].rstrip(b"\n")
    out = head + b"\n" + block + raw[i:]
    open(path, "wb").write(out)
    print("ok:", path)
