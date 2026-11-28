# Ervisio Files

Gestore file per Android in stile Material You, con il supporto ai **percorsi di rete SFTP, SMB e WebDAV**.

| Funzione | Dettagli |
|---|---|
| Sfoglia | Categorie, recenti, preferiti, memoria interna/SD, vista elenco e griglia, ordinamento |
| Operazioni | Copia, sposta, rinomina, elimina, nuovo file/cartella, proprietà, condivisione |
| Archivi | Sfoglia ed estrai zip, 7z, rar, tar, gz, bz2, xz (anche con password); crea zip, 7z, tar.gz |
| Editor | Editor di testo integrato con modelli (testo, Markdown, JSON, HTML, CSV) |
| Ordina e filtra | Ovunque: nome, ultima modifica, dimensioni, tipo; filtri per tipo, data, dimensioni, nome |
| Percorsi di rete | SFTP, SMB 2/3, WebDAV: sfoglia, apri, carica, scarica, copia tra dispositivo e server |
| Pulisci | Spazzatura, duplicati, file grandi, vecchi screenshot/download, APK, cartelle vuote |
| Condividi | Invio/ricezione via Wi-Fi da browser con codice QR |
| Cartella protetta | File privati protetti da PIN |
| Visualizzatore | Immagini, video, audio, PDF, testo |
| Selettore | Selettore di file e cartelle per le altre app, "Apri con" per archivi, testi e media |
| Aspetto | Tema chiaro/scuro, colore d'accento (palette, personalizzato o Material You) |
| Lingue | Inglese (predefinita), italiano, spagnolo, francese, tedesco, portoghese |

Requisiti: Android 8.0 (API 26) o successivo.

## Installazione

Scarica l'APK dall'ultima [release](../../releases/latest) e installalo. Al primo avvio concedi
l'autorizzazione "Accesso a tutti i file".

## Sviluppo

```bash
./gradlew testDebugUnitTest      # test unitari, integrazione (SFTP/WebDAV) e UI (Robolectric)
./gradlew assembleRelease        # APK firmato in app/build/outputs/apk/release/
```

Il test SMB gira contro un vero server Samba quando è impostata `SMB_TEST_HOST`
(vedi `.github/scripts/setup-samba.sh`).

### Struttura

- `vfs/` – astrazione comune del file system (`FileProvider`) e implementazioni locale, SFTP (sshj), SMB (smbj), WebDAV (OkHttp)
- `domain/` – operazioni sui file, archivi, analisi della pulizia, MediaStore
- `data/` – impostazioni, connessioni salvate (segreti cifrati con Android Keystore)
- `share/` – server HTTP per la condivisione Wi-Fi
- `ui/` – Jetpack Compose + Material 3

## CI e release

A ogni push la GitHub Action `CI`:
1. esegue tutti i test, compreso SMB contro Samba;
2. compila l'APK release firmato;
3. lo installa su un emulatore Android 14 e verifica avvio e connessione SMB reale;
4. se `versionName` in `version.properties` è nuova, pubblica la release `v<versione>` con l'APK.

### Firma

La chiave di firma **non** è nel repository. La CI la legge da quattro secret del repository
(Settings → Secrets and variables → Actions):

| Secret | Contenuto |
|---|---|
| `ERVISIO_KEYSTORE_BASE64` | il file `.jks` codificato in base64 |
| `ERVISIO_KEYSTORE_PASSWORD` | password del keystore |
| `ERVISIO_KEY_ALIAS` | alias della chiave (`ervisio`) |
| `ERVISIO_KEY_PASSWORD` | password della chiave |

Senza secret la CI esegue comunque test e smoke test, ma non pubblica release.
Conserva la chiave in un posto sicuro: senza la stessa chiave gli aggiornamenti non si
installano sopra la versione esistente.

Per una build release firmata in locale crea `signing/keystore.properties` (ignorato da git) con
`storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
