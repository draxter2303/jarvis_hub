# Protocollo dati di Jarvis Hub

Jarvis Hub raccoglie i dati delle app Jarvis e li rende disponibili a Claude e alle future app `.exe`.

```
 Jarvis Focus ───┐                         ┌──► Claude (riassunto condiviso, oppure file su Google Drive)
 Diario allen. ──┼──► JARVIS HUB ──────────┼──► jarvis_hub.json sincronizzato (Drive → cartella sul PC)
 Google Calendar ┤    (telefono)           └──► Server Wi-Fi  http://IP:8765/api/v1/...  (app .exe)
 PC (.exe) ──────┘  ◄── POST /api/v1/packet
```

Ci sono due formati:

- **`jarvis.packet/1`**: quello che le app **mandano** all'hub.
- **`jarvis.hub/1`**: quello che l'hub **esporta**, cioè tutte le fonti più i riassunti calcolati.

---

## 1. Pacchetto `jarvis.packet/1`

```json
{
  "schema": "jarvis.packet/1",
  "source": "focus",
  "app": "Jarvis Focus",
  "app_version": "1.1",
  "sent_at": 1764770000000,
  "snapshot": { "...": "stato attuale completo" },
  "snapshot_merge": false,
  "events": [ { "id": "f_1764770000000", "type": "session", "start": 1764770000000, "...": "..." } ],
  "delete": [ "id_da_togliere" ]
}
```

| Campo | Obbligatorio | Regola |
|---|---|---|
| `schema` | sì | Deve iniziare con `jarvis.packet/` |
| `source` | sì | Nome della fonte, `[a-z0-9_-]`, massimo 32 caratteri. Nomi noti: `focus`, `training`, `plan`, `sveglia`, `voce`; dal PC `focus_pc`, `studio`, `voce_pc`. Qualsiasi altro nome viene salvato come fonte generica |
| `snapshot` | uno tra snapshot, events, delete | **Sostituisce** lo stato precedente della fonte. Con `"snapshot_merge": true` aggiorna solo le chiavi presenti |
| `events` | | Gli eventi vengono **aggiunti o sostituiti in base a `id`**: rimandarli non crea doppioni. L'hub tiene i 3000 più recenti per fonte |
| `delete` | | Elenco di `id` di eventi da togliere |
| `app`, `app_version`, `sent_at` | no | Informazioni mostrate nella dashboard |

L'hub ordina gli eventi per data. La prende da `start` (o `t`, `time`), in millisecondi (accetta anche i secondi), oppure da `date` (`aaaa-mm-gg`).

Puoi mandare più pacchetti insieme in un array JSON `[ {...}, {...} ]` oppure in `{"packets": [ ... ]}`. Ogni invio può pesare al massimo 4 MB, ma via provider conviene restare sotto i 500 KB (limite Binder di Android): manda solo gli eventi nuovi.

### Formati consigliati per fonte

L'hub usa questi campi per la dashboard e per il riassunto a Claude. Tutti gli altri campi vengono comunque conservati ed esportati.

**Fonti delle app del PC** (dalla versione 1.2 dell'hub)
- `focus_pc` (Jarvis Focus PC): stesso formato di `focus`. L'hub somma telefono e PC in statistiche, grafici e riassunto; le sessioni `mirror` (il PC segue una sessione del telefono) non si contano due volte.
- `studio` (Jarvis Studio Link): progressi del sistema di studio in Claude Code (esami, domande, ripassi, simulazioni). Compare nella scheda STUDIO e in `derived.archive`.
- `voce_pc` (Jarvis Voce PC): eventi `note` con `text`, più lo stato e il consumo di token. Le note di `voce` e `voce_pc` sono in `derived.notes`.

**`focus` (Jarvis Focus)**
```json
{
  "snapshot": {
    "goal_min": 300,
    "streak": 4,
    "days": { "2026-12-03": { "Fisica": 3600, "Chimica": 1800 } },
    "sessions_by_day": { "2026-12-03": 2 },
    "distractions_by_day": { "2026-12-03": 1 },
    "running": { "title": "Studio 2h", "subject": "Fisica", "phase": "FOCUS", "ends_at": 1764773600000 }
  },
  "events": [
    { "id": "f_1764770000000", "type": "session", "start": 1764770000000, "end": 1764777200000,
      "title": "Studio 2h", "subject": "Fisica", "kind": "studio2h",
      "focus_sec": 6000, "completed": true, "distractions": 1 }
  ]
}
```
`days` contiene i secondi per giorno e materia: è lo stesso oggetto che Focus salva già in `Store` (chiave `focus`). Se manca, l'hub calcola i totali dagli eventi `session`.

**`training` (Diario allenamenti)**
Gli eventi sono le sessioni del Diario così come sono (`id` `s_...`, `date`, `day`, `start`, `end`, `dur`, `rpe`, `note`, `week`, `entries`, `sets`, `prs`).
```json
{
  "snapshot": { "plan_start": "2026-11-16", "week": 3, "goals": { "fl_full": 8 },
                "lib": { "c_xyz": { "name": "Esercizio creato da me", "type": "wr" } } },
  "snapshot_merge": true,
  "events": [ { "id": "s_1764760000000", "date": "2026-12-03", "day": 4, "dur": 6600, "rpe": 8,
                "entries": { "fl_full": [ { "v": { "t": "5" } } ] }, "sets": 1, "prs": ["fl_full"] } ]
}
```
`lib` serve solo per gli esercizi che hai creato tu: quelli della scheda l'hub li conosce già per nome.

**`plan` (futura app di pianificazione)**
È lo stesso formato che l'hub produce leggendo Google Calendar (fonte `calendar`). Se c'è `plan`, la dashboard usa quella al posto del calendario.
```json
{
  "snapshot": {
    "week_start": "2026-11-30",
    "days": [
      { "date": "2026-12-03", "weekday": "GIO", "items": [
        { "start": "13:00", "end": "15:00", "title": "Studio Fisica", "tag": "studio", "jarvis": true }
      ] }
    ]
  }
}
```
`tag` può valere `studio`, `allenamento`, `routine` o `altro`. Se manca, l'hub lo deduce dal titolo.

---

## 2. Mandare dati dal telefono (app Android)

### Provider (il canale principale)

Copia `integrazione/JarvisHubLink.java` nell'app e cambia la riga `package`. Poi:

```java
JSONObject p = JarvisHubLink.packet("focus", "Jarvis Focus", "1.1");
p.put("snapshot", snapshot);
p.put("events", new JSONArray().put(sessione));
JarvisHubLink.sendAsync(context, p);   // non blocca e non lancia mai eccezioni
```

Sotto c'è `ContentResolver.call(content://com.draxter.jarvishub.data, "packet", json, null)`, che restituisce un `Bundle` con `status` = `ok` | `pending` | `error` e `message`.

- **Autorizzazione:** `com.draxter.jarvisfocus`, `com.draxter.jarvissveglia`, `it.draxter.diario` e `com.draxter.jarvisplan` sono già autorizzate. Ogni altra app riceve `pending` e compare nella dashboard con i pulsanti AUTORIZZA e BLOCCA.
- **Android 11+:** l'app che manda i dati, se ha `targetSdk` 30 o superiore (come Jarvis Focus), deve dichiarare nel manifest:
  ```xml
  <queries>
      <provider android:authorities="com.draxter.jarvishub.data" />
  </queries>
  ```
- Anche **leggere** funziona: `query(content://com.draxter.jarvishub.data/snapshot)` restituisce una riga con la colonna `json` (l'esportazione completa), `/day` la giornata di oggi (colonna `json`) e `/summary` la colonna `text`.

### Dove agganciarlo nelle app esistenti

**Jarvis Focus.** In `Store.endSession(completed)`, dopo aver salvato:
```java
JSONObject ev = new JSONObject();
ev.put("id", "f_" + sessionStart());
ev.put("type", "session");
ev.put("start", sessionStart());
ev.put("end", System.currentTimeMillis());
ev.put("title", title());
ev.put("subject", subject());
ev.put("kind", kind());
ev.put("focus_sec", sessionFocusSec());
ev.put("completed", completed);
ev.put("distractions", distractions());
JSONObject snap = new JSONObject();
snap.put("goal_min", goalMin());
snap.put("streak", streak());
snap.put("days", obj("focus"));
snap.put("sessions_by_day", obj("sessions"));
snap.put("distractions_by_day", obj("distr"));
JSONObject p = JarvisHubLink.packet("focus", "Jarvis Focus", BuildConfig.VERSION_NAME);
p.put("snapshot", snap);
p.put("events", new JSONArray().put(ev));
JarvisHubLink.sendAsync(appCtx, p); // appCtx: il Context ricevuto dal costruttore di Store, salvato in un campo
```
Il codice va dentro un `try { ... } catch (JSONException ignored) {}`. Serve anche l'elemento `<queries>` nel manifest.

**Diario allenamenti (WebView).** Nella classe `Bridge` di `MainActivity`:
```java
@JavascriptInterface
public void sendToHub(String json) {
    try { JarvisHubLink.sendAsync(MainActivity.this, new JSONObject(json)); } catch (Exception ignored) {}
}
```
E nell'app web, alla fine di `finishSave` (e con `delete:[id]` in `delsessionYes`):
```js
if (window.AndroidBridge && AndroidBridge.sendToHub) AndroidBridge.sendToHub(JSON.stringify({
  schema: 'jarvis.packet/1', source: 'training', app: 'Diario allenamenti', app_version: '2.3',
  snapshot: { plan_start: state.meta.start, week: curWeek(), goals: state.cfg.goals },
  snapshot_merge: true, events: [s]
}));
```

**Già oggi, senza aggiornare il Diario:** apri Altro › Esporta backup (JSON) e scegli **Jarvis Hub** dalla lista di condivisione. L'hub riconosce il backup (`{"v":2,"sessions":[...]}`) e non crea doppioni.

### Altri canali
- **Condivisione Android:** testo o file `.json` condiviso verso "Invia a Jarvis Hub".
- **Importa file:** pulsante IMPORTA UN FILE .JSON nella dashboard.
- Si possono importare pacchetti, backup del Diario e anche un `jarvis_hub.json`, che serve a ripristinare tutto su un altro telefono.

---

## 3. Server Wi-Fi (per le app .exe)

Si accende dalla dashboard, riquadro **Server Wi-Fi**. Resta attivo con una notifica fissa finché non lo spegni.

| Metodo | Percorso | Codice | Risposta |
|---|---|---|---|
| GET | `/api/v1/ping` | no | nome, versione, elenco endpoint |
| GET | `/api/v1/snapshot` | sì | esportazione `jarvis.hub/1` |
| GET | `/api/v1/summary` | sì | riassunto in italiano (Markdown) |
| GET | `/api/v1/sources/{nome}` | sì | una fonte (`focus`, `training`, `calendar`, ...) |
| GET | `/api/v1/day` | sì | giornata di oggi `jarvis.day/1` (sezione 6) |
| POST | `/api/v1/packet` | sì | `{"status":"ok"\|"error","message":...}` |

- **Codice:** header `Authorization: Bearer ABCDE-FGHJK` oppure `?token=ABCDEFGHJK` (il trattino è facoltativo). NUOVO CODICE lo cambia.
- **Porta:** 8765.
- **Scoperta automatica:** manda in broadcast UDP `JARVIS_HUB_DISCOVER` sulla porta 8766 e il telefono risponde `{"app":"Jarvis Hub","port":8765,"device":...}`.
- I dati mandati dal PC compaiono nel registro con provenienza `wifi:IP`.

```bash
curl -H "Authorization: Bearer ABCDE-FGHJK" http://192.168.1.23:8765/api/v1/summary
curl -X POST -H "Authorization: Bearer ABCDE-FGHJK" --data @pacchetto.json http://192.168.1.23:8765/api/v1/packet
```

Un client completo, solo libreria standard Python e trasformabile in `.exe` con PyInstaller, è in `pc/jarvis_hub_client.py`.

---

## 4. Esportazione `jarvis.hub/1`

L'hub la riscrive ogni volta che arrivano dati, ogni 3 ore e a ogni apertura dell'app:
- in `Android/data/com.draxter.jarvishub/files/jarvis_hub.json` e `jarvis_hub.md`;
- nel **file sincronizzato**, se l'hai scelto (per esempio `Jarvis/jarvis_hub.json` su Google Drive: Claude lo legge con il connettore Drive, il PC dalla cartella Drive).

```json
{
  "schema": "jarvis.hub/1",
  "generated_at": "2026-12-03T14:20:00+01:00",
  "generated_at_ms": 1764768000000,
  "hub": { "app": "Jarvis Hub", "version": "1.0", "device": "..." },
  "owner": "Draxter",
  "summary_it": "# Jarvis Hub · dati di Draxter ...",
  "derived": {
    "plan":     { "from": "calendar|plan|none", "today": [], "week": [], "next_week": [], "study_blocks_week": 7, "training_blocks_week": 7 },
    "study":    { "has_data": true, "today_sec": 5400, "goal_min": 300, "week_sec": 12600, "streak_days": 4,
                  "last7": [ { "date": "...", "weekday": "GIO", "sec": 5400 } ], "by_subject_7d": { "Fisica": 3600 } },
    "training": { "has_data": true, "week_count": 3, "week_sec": 19800, "week_avg_rpe": 7.7, "plan_week": 3,
                  "skills": [ { "id": "fl_full", "name": "Front lever", "unit": "s", "best": 5, "last": 5, "goal": 8 } ],
                  "recent": [ { "date": "...", "name": "Front lever", "dur_min": 110, "exercises": [ { "exercise": "...", "sets": "3s · 5s" } ] } ] }
  },
  "sources": { "focus": { "app": "...", "updated_at": 0, "from": "...", "snapshot": {}, "events": [] } }
}
```

`derived` contiene i numeri già calcolati, pronti per un'app. `sources` contiene i dati originali, al massimo 400 eventi per fonte (`events_truncated` dice quanti ne sono stati tolti). `summary_it` è il testo pensato per Claude.

Record delle skill: per le tenute conta il tempo massimo. Per la one arm pull-up conta l'elastico più leggero (meno kg è meglio). Per gli esercizi con carico l'hub usa l'1RM stimato con la formula di Epley.

---

## 5. File per il widget `jarvis.widget/1` (dalla versione 1.3)

Per il widget Android di Claude l'hub scrive anche un file leggero, **`jarvis_widget.json`**, nella cartella `Jarvis` di Google Drive. Si collega nella scheda **DATI**, riquadro "Widget di Claude":
- **CREA IN DRIVE/JARVIS** crea il file con tipo MIME `text/plain`, così il connettore Drive lo legge come testo. Se Android cambia il nome, l'hub prova a riportarlo esattamente a `jarvis_widget.json`.
- **SCEGLI ESISTENTE** collega il file che c'è già. Usalo per non creare un secondo file con lo stesso nome.

Il riquadro mostra quando il file è stato scritto l'ultima volta, il nome, il tipo e la dimensione, e avvisa se il nome o il tipo sono sbagliati.

L'hub riscrive il file ogni volta che arrivano dati (anche a fine sessione di Focus), ogni 3 ore, a ogni apertura dell'app e quando cambi i capitoli fatti. Una copia sta sempre anche in `Android/data/com.draxter.jarvishub/files/jarvis_widget.json`. Il file pesa al massimo 4 KB: oltre quella soglia l'hub non lo scrive e segnala l'errore.

```json
{
  "schema": "jarvis.widget/1",
  "generated_at": "2026-12-16T18:30:00+01:00",
  "generated_at_ms": 1765906200000,
  "exam": { "title": "ESAME semestre filtro", "start_ms": 1799661600000, "start_iso": "2027-01-11T11:00:00+01:00" },
  "today": { "sec": 5400, "goal_min": 300, "pct": 30 },
  "week": { "sec": 12600, "planned_sec": 36000, "pct": 35 },
  "program": { "has_data": true, "done": 40, "total": 98, "pct": 41,
               "subjects": [ { "name": "Biologia", "done": 20, "total": 42 },
                             { "name": "Fisica", "done": 12, "total": 27 },
                             { "name": "Chimica", "done": 8, "total": 29 } ] },
  "streak_days": 4
}
```

| Campo | Come si calcola |
|---|---|
| `exam` | Primo evento **futuro** di Google Calendar, fino a 120 giorni avanti, con `ESAME` (maiuscolo) nel titolo. Il prefisso `[Jarvis …]` viene tolto dal titolo. Gli eventi già iniziati non contano. `null` se non c'è nessun esame |
| `today` | `sec`: secondi studiati oggi, telefono e PC insieme (come `derived.study`). `goal_min`: obiettivo di Focus. `pct` = sec / (goal_min × 60) × 100 |
| `week` | `sec`: secondi studiati da lunedì. `planned_sec`: durata dei blocchi con tag `studio` nel piano di questa settimana. `pct` = sec / planned_sec × 100, `null` se planned_sec è 0 |
| `program` | Capitoli fatti del programma del secondo appello (Biologia 42, Fisica 27, Chimica 29). Se Jarvis Studio Link manda `snapshot.program.subjects` (vedi sotto) valgono quelli; altrimenti valgono quelli segnati con +1/−1 nella scheda STUDIO, sezione "Programma". `has_data` è `false` finché non c'è nessun dato |
| `streak_days` | Giorni di fila con almeno 25 minuti di studio (come `derived.study.streak_days`) |

Tutte le percentuali sono interi arrotondati, senza limite a 100. Il file non contiene altri campi né altri dati personali.

**Capitoli da Jarvis Studio Link (facoltativo).** Studio Link può aggiungere al suo `snapshot` questo oggetto:
```json
"program": { "subjects": [ { "name": "Biologia", "done": 20, "total": 42 }, { "name": "Fisica", "done": 12, "total": 27 }, { "name": "Chimica", "done": 8, "total": 29 } ] }
```
Ogni materia deve avere `name`, `done` e `total` maggiore di 0. Quando arriva, la sezione "Programma" della scheda STUDIO mostra quei numeri e nasconde i pulsanti +1/−1. Gli argomenti interrogati (`topics_asked`) non vengono usati come capitoli fatti, perché misurano un'altra cosa.

---

## 6. Giornata `jarvis.day/1` (dalla versione 1.4)

La **GIORNATA** risponde a due domande: *a che punto sono di oggi* e *cosa ho fatto oggi*. L'hub la calcola mettendo insieme quello che mandano **tutte** le app Jarvis (Focus, Focus PC, Diario, Studio Link, Sveglia, Voce, Voce PC e qualsiasi altra fonte). Serve soprattutto a **Jarvis Voce** e **Jarvis Voce PC**, che la leggono per rispondere a «a che punto sono?», «cosa ho fatto oggi?», «com'è andata la giornata?» e la passano a Claude quando serve.

Dove si trova:
- `derived.day` nell'esportazione `jarvis.hub/1` (quindi anche in `jarvis_hub.json` su Drive);
- `GET /api/v1/day` sul server Wi-Fi (più leggera dell'esportazione intera);
- `query(content://com.draxter.jarvishub.data/day)`: una riga, colonna `json`;
- nella dashboard, scheda **OGGI**, riquadro **GIORNATA · REGISTRO DELLE APP**;
- in Jarvis Desktop, scheda **GIORNATA** (la calcola anche da solo con `jarvis_core/day.py`, con le stesse regole, aggiungendo il registro locale del PC).

```json
{
  "schema": "jarvis.day/1",
  "date": "2026-12-16", "weekday": "MER", "now_ms": 1765922760000, "now": "23:06", "phase": "sera",
  "plan": {
    "from": "calendar",
    "items": [ { "start": "09:00", "end": "11:00", "title": "Studio Biologia", "tag": "studio", "status": "fatto", "focus_sec": 6000 },
               { "start": "18:00", "end": "19:30", "title": "Front lever", "tag": "allenamento", "status": "saltato" } ],
    "total": 5, "passed": 5, "done": 4, "skipped": 1, "left": 0, "pct": 100,
    "current": null, "next": null, "next_in_min": 0
  },
  "study": { "sec": 15600, "goal_min": 300, "pct": 87, "planned_sec": 18000, "sessions": 4, "distractions": 1, "running": null },
  "training": { "sessions": 0, "done": false },
  "timeline": [
    { "id": "focus:f_1765872000000", "at": 1765872000000, "time": "09:00", "end_time": "10:50", "source": "focus", "app": "Jarvis Focus",
      "device": "telefono", "kind": "studio", "title": "Biologia", "detail": "Studio 2h · 1h 40m di concentrazione", "text": "Biologia — Studio 2h · 1h 40m di concentrazione" },
    { "id": "voce_pc:vpc_act_1765900000000", "at": 1765900000000, "time": "16:46", "source": "voce_pc", "app": "Jarvis Voce PC",
      "device": "pc", "kind": "azione", "title": "Timer di 25 minuti", "text": "Timer di 25 minuti" }
  ],
  "counts": { "focus": 3, "focus_pc": 1, "studio": 2, "voce_pc": 1 },
  "last": { "...": "ultima riga del registro" },
  "summary_it": "Sono le 23:06. Piano: 5 impegni su 5 passati (4 fatti, 1 saltato). Per oggi gli impegni sono finiti. Studio: 4h 20m su 5h 00m (87%), 4 sessioni. Allenamento non ancora registrato. 7 attività registrate dalle app Jarvis."
}
```

| Campo | Regola |
|---|---|
| `plan.items[].status` | `da_fare` (non è ancora iniziato), `in_corso`, poi, a impegno finito: per `studio` **fatto** se le sessioni di Focus (telefono o PC) sovrapposte valgono almeno 25 minuti (o metà del blocco, se è più corto), **parziale** se meno, **saltato** se zero; per `allenamento` **fatto** se oggi c'è una sessione del Diario, altrimenti **saltato**; per gli altri tag **passato**. Gli eventi "tutto il giorno" non contano |
| `plan.done` | impegni `fatto` + `passato`. `passed` = impegni già finiti, `pct` = passed / total |
| `study` | Come `derived.study` (telefono e PC insieme). `planned_sec` = durata dei blocchi `studio` di oggi. `running` = sessione in corso, tolta se è finita da più di 15 minuti |
| `timeline` | Eventi di oggi di **tutte** le fonti tranne `calendar` e `plan`, in ordine di tempo, al massimo gli ultimi 80. Le sessioni `mirror` di Focus PC non compaiono (sono già quelle del telefono). `kind`: `studio`, `allenamento`, `ripasso` (Studio Link), `nota`, `azione` (Voce), `domanda` (comandi registrati da Jarvis Voce), `sveglia`, `attivita` |
| `summary_it` | Due o tre frasi già pronte da leggere ad alta voce |

### Come far comparire un'attività nel registro

Basta mandare all'hub un evento con data di oggi (`start` in millisecondi o `date`) e un `id`. L'hub sa già leggere le sessioni di Focus, gli allenamenti del Diario, le interrogazioni di Studio Link (`type: quiz`) e le note di Voce (`type: note`). Per tutto il resto usa, nell'ordine, `log`, `title`, `text`, `label`, `name`. Il campo **`log`** (una frase breve) vale per qualsiasi fonte e diventa il dettaglio della riga.

Le app vocali mandano le azioni che fanno come eventi `action`:
```json
{ "id": "va_1765900000000", "type": "action", "start": 1765900000000, "action": "timer", "log": "Timer di 25 minuti" }
```
`action` può valere `timer`, `sveglia`, `promemoria`, `evento`, `apri` o `condividi` (le note restano eventi `note`). Jarvis Voce usa la fonte `voce`, Jarvis Voce PC la fonte `voce_pc`. Le domande non vengono registrate, a meno che in Jarvis Voce non sia attiva l'opzione che manda i comandi all'hub: allora gli eventi `command` compaiono come «Chiesto a Jarvis: …».
