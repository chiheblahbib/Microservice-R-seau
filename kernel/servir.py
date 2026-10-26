# Sert en lecture seule, sur 127.0.0.1:8765, les deux seuls dossiers dont la page de configuration a
# besoin : drrrs-back/jasper (les modeles .jrxml) sous /jasper/, et drrrs-back/kernel (configuration.js)
# sous /kernel/. Rien d'autre du depot n'est atteignable : application-dev.properties, en particulier,
# porte les mots de passe des bases.
#
# CORS pour les deux pages d'ou la configuration peut se lancer, qui lisent les fichiers par fetch : le
# front local (http://localhost.picosoft.biz:4200) et les fronts deployes d'arcep-dev (kernel, DRRRS).
#   python -I kernel/servir.py
import functools, http.server, os, sys, urllib.parse

ICI = os.path.dirname(os.path.abspath(__file__))
DEPOT = os.path.dirname(ICI)
RACINES = {'/jasper/': os.path.join(DEPOT, 'jasper'), '/kernel/': ICI}
ORIGINES = {'http://localhost.picosoft.biz:4200', 'https://arcep-dev.picosoft.biz'}
INTROUVABLE = os.path.join(ICI, '__introuvable__')


class Gestionnaire(http.server.SimpleHTTPRequestHandler):

    def translate_path(self, path):
        chemin = urllib.parse.unquote(urllib.parse.urlsplit(path).path)
        for prefixe, dossier in RACINES.items():
            if chemin.startswith(prefixe):
                cible = os.path.normpath(os.path.join(dossier, chemin[len(prefixe):]))
                if os.path.commonpath([cible, dossier]) == dossier and os.path.isfile(cible):
                    return cible
        return INTROUVABLE

    def list_directory(self, path):
        self.send_error(404)
        return None

    def end_headers(self):
        origine = self.headers.get('Origin')
        if origine in ORIGINES:
            self.send_header('Access-Control-Allow-Origin', origine)
        self.send_header('Vary', 'Origin')
        # La page est sur le reseau prive ou public, le serveur sur la boucle locale.
        self.send_header('Access-Control-Allow-Private-Network', 'true')
        self.send_header('Cache-Control', 'no-store')
        super().end_headers()

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header('Access-Control-Allow-Methods', 'GET, OPTIONS')
        self.send_header('Access-Control-Allow-Headers', '*')
        self.end_headers()


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    print('Sert', RACINES['/jasper/'], 'sous http://127.0.0.1:8765/jasper/')
    print('Sert', RACINES['/kernel/'], 'sous http://127.0.0.1:8765/kernel/')
    http.server.ThreadingHTTPServer(('127.0.0.1', 8765), Gestionnaire).serve_forever()
