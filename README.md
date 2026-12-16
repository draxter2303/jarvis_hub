# Jarvis Hub — il centro dati di Jarvis

App Android del progetto Jarvis, con la stessa grafica sci-fi di Jarvis Focus e Jarvis Sveglia.
Raccoglie in un unico posto:

- **Piano della settimana**: letto da Google Calendar (eventi `[Jarvis Routine]` e gli altri impegni), oppure inviato dalla futura app di pianificazione
- **Studio**: le sessioni di Jarvis Focus (ore per materia, uscite dall'app, giorni di fila)
- **Allenamento**: le sessioni del Diario (scheda calisthenics e palestra), con i record delle quattro skill

Poi rimanda i dati:

- **a Claude**: pulsante "Invia il riassunto a Claude", oppure il file `jarvis_hub.json` tenuto aggiornato su Google Drive (Claude lo legge dal connettore Drive)
- **alle future app .exe**: server Wi-Fi con codice (`/api/v1/snapshot`, `/api/v1/packet`) e scoperta automatica, oppure il file sincronizzato su Drive

Il formato dei dati e come collegare le altre app sono in **[PROTOCOLLO.md](PROTOCOLLO.md)**.

## Compilare l'APK

- **Con GitHub:** carica questa cartella in un repository (per esempio `draxter2303/jarvis_hub`). Ad ogni push il workflow
  `.github/workflows/build.yml` compila `JarvisHub.apk` e lo pubblica nella release **"ultima"**.
- **Senza Gradle (Linux):** `./build.sh`, con `apt install aapt apksigner zipalign dalvik-exchange libandroid-23-java`.
- **Android Studio:** File → Open → questa cartella.

Ogni APK è firmata con la stessa chiave (`app/jarvishub.jks`), quindi le nuove versioni si installano sopra le vecchie.
Il codice è Java 8 senza librerie esterne e senza lambda, così si compila con tutti e tre i metodi.

## Struttura

| File | Cosa fa |
|---|---|
| `MainActivity` | Cinque schede con barra in basso: Oggi, Studio, Allenamento, Piano, Dati |
| `TabToday` … `TabData` | Contenuto di ogni scheda (anelli, grafici, storici, invio dati) |
| `Widget` | Il file leggero `jarvis_widget.json` (`jarvis.widget/1`) per il widget Android di Claude |
| `History` | Storici e progressi: studio per giorno/settimana/materia, serie delle skill, record, piano vs fatto |
| `Charts` | Grafici disegnati a mano: barre, linee, anelli, calendario a quadretti, barre a strati |
| `DetailActivity` | Dettaglio di una fonte con il JSON grezzo |
| `ImportActivity` | Riceve condivisioni (backup del Diario, pacchetti, file .json) |
| `HubProvider` | `content://com.draxter.jarvishub.data`: canale di sincronizzazione per le altre app |
| `Ingest` | Legge pacchetti, backup del Diario ed esportazioni; unisce gli eventi senza doppioni |
| `PlanReader` | Legge Google Calendar (14 giorni da lunedì) |
| `Derive` | Calcola i riassunti (ore di studio, record delle skill, piano di oggi) |
| `Export` | Scrive `jarvis_hub.json` e `jarvis_hub.md` (locale + file sincronizzato) |
| `LanServer`, `ServerService` | Server HTTP e scoperta UDP sulla rete Wi-Fi |
| `SyncJob` | Aggiornamento ogni 3 ore, anche dopo il riavvio |
| `integrazione/JarvisHubLink.java` | Da copiare in Jarvis Focus e nel Diario per mandare i dati |
| `pc/jarvis_hub_client.py` | Client di esempio per le app .exe |
