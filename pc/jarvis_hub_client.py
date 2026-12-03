#!/usr/bin/env python3
"""
Client di esempio per le future app .exe: legge e manda dati a Jarvis Hub sul telefono.

Solo libreria standard, quindi si trasforma in .exe con:  pyinstaller --onefile jarvis_hub_client.py

Uso:
  python jarvis_hub_client.py trova                         # cerca il telefono sulla rete Wi-Fi
  python jarvis_hub_client.py riassunto --codice ABCDE-FGHJK
  python jarvis_hub_client.py dati      --codice ABCDE-FGHJK [--salva jarvis_hub.json]
  python jarvis_hub_client.py manda pacchetto.json --codice ABCDE-FGHJK
  python jarvis_hub_client.py file "G:\\Il mio Drive\\Jarvis\\jarvis_hub.json"   # senza rete: file sincronizzato

Su Jarvis Hub accendi "Server Wi-Fi" e leggi indirizzo e codice nel riquadro.
"""
import argparse
import json
import socket
import sys
import urllib.error
import urllib.request

PORTA_HTTP = 8765
PORTA_SCOPERTA = 8766


def trova(timeout=2.0):
    """Manda un broadcast UDP e ritorna (ip, info) del primo Jarvis Hub che risponde, o None."""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
    s.settimeout(timeout)
    try:
        for dest in ("255.255.255.255", "<broadcast>"):
            try:
                s.sendto(b"JARVIS_HUB_DISCOVER", (dest, PORTA_SCOPERTA))
            except OSError:
                pass
        dati, (ip, _) = s.recvfrom(2048)
        return ip, json.loads(dati.decode("utf-8"))
    except socket.timeout:
        return None
    finally:
        s.close()


class JarvisHub:
    def __init__(self, ip, codice, porta=PORTA_HTTP):
        self.base = f"http://{ip}:{porta}/api/v1"
        self.codice = codice.replace("-", "").strip().upper()

    def _richiesta(self, metodo, percorso, corpo=None):
        req = urllib.request.Request(self.base + percorso, method=metodo, data=corpo)
        req.add_header("Authorization", "Bearer " + self.codice)
        if corpo is not None:
            req.add_header("Content-Type", "application/json; charset=utf-8")
        # niente proxy: il telefono è sulla rete di casa
        apri = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        try:
            with apri.open(req, timeout=10) as r:
                return r.read().decode("utf-8")
        except urllib.error.HTTPError as e:
            raise RuntimeError(f"Jarvis Hub ha risposto {e.code}: {e.read().decode('utf-8', 'replace')}")

    def ping(self):
        return json.loads(self._richiesta("GET", "/ping"))

    def dati(self):
        """Esportazione completa jarvis.hub/1 (dict)."""
        return json.loads(self._richiesta("GET", "/snapshot"))

    def riassunto(self):
        """Riassunto in italiano (Markdown), lo stesso che l'app manda a Claude."""
        return self._richiesta("GET", "/summary")

    def fonte(self, nome):
        return json.loads(self._richiesta("GET", "/sources/" + nome))

    def manda(self, pacchetto):
        """Manda un pacchetto jarvis.packet/1 (dict). Ritorna la risposta dell'hub."""
        corpo = json.dumps(pacchetto, ensure_ascii=False).encode("utf-8")
        return json.loads(self._richiesta("POST", "/packet", corpo))


def main():
    ap = argparse.ArgumentParser(description="Client di Jarvis Hub")
    ap.add_argument("comando", choices=["trova", "riassunto", "dati", "manda", "file"])
    ap.add_argument("percorso", nargs="?", help="file del pacchetto (manda) o file sincronizzato (file)")
    ap.add_argument("--ip", help="indirizzo del telefono (se manca lo cerco da solo)")
    ap.add_argument("--porta", type=int, default=PORTA_HTTP)
    ap.add_argument("--codice", help="codice mostrato in Jarvis Hub")
    ap.add_argument("--salva", help="salva i dati in questo file")
    a = ap.parse_args()
    sys.stdout.reconfigure(encoding="utf-8")

    if a.comando == "file":
        with open(a.percorso, encoding="utf-8") as f:
            print(json.load(f)["summary_it"])
        return

    ip = a.ip
    if a.comando == "trova" or not ip:
        t = trova()
        if not t:
            sys.exit("Nessun Jarvis Hub trovato: accendi il server Wi-Fi nell'app o passa --ip.")
        ip = t[0]
        print(f"Trovato {t[1].get('device')} su {ip}:{t[1].get('port')}", file=sys.stderr)
        if a.comando == "trova":
            return
    if not a.codice:
        sys.exit("Serve --codice (lo vedi nell'app, riquadro Server Wi-Fi).")
    hub = JarvisHub(ip, a.codice, a.porta)
    if a.comando == "riassunto":
        print(hub.riassunto())
    elif a.comando == "dati":
        d = hub.dati()
        testo = json.dumps(d, ensure_ascii=False, indent=1)
        if a.salva:
            with open(a.salva, "w", encoding="utf-8") as f:
                f.write(testo)
            print(f"Salvato in {a.salva} ({len(d.get('sources', {}))} fonti)")
        else:
            print(testo)
    elif a.comando == "manda":
        with open(a.percorso, encoding="utf-8") as f:
            print(hub.manda(json.load(f)))


if __name__ == "__main__":
    main()
