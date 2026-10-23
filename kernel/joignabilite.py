# Lecture seule : ce qui repond, avant de commencer la seance de configuration du kernel. Les adresses
# internes sont lues dans application-dev.properties ; le reste est fixe (front et back locaux, serveur
# des modeles, passerelle publique).
#   python -I kernel/joignabilite.py
import io, os, re, socket, sys, urllib.request

sys.stdout.reconfigure(encoding='utf-8', errors='replace')
ICI = os.path.dirname(os.path.abspath(__file__))
PROPS = io.open(os.path.join(os.path.dirname(ICI), r'src\main\resources\application-dev.properties'), encoding='utf-8').read()


def propriete(cle):
    m = re.search(r'^' + re.escape(cle) + r'=(.*)$', PROPS, re.M)
    return m.group(1).strip() if m else ''


def hote_port(url):
    m = re.match(r'(?:jdbc:postgresql|https?)://([^:/]+):?(\d*)', url)
    if not m:
        return None, None
    return m.group(1), int(m.group(2) or (443 if url.startswith('https') else 80))


CIBLES = []
for nom, cle in [('base ARCEP-DEV (Flowable, kernel)', 'spring.datasource.flowable.url'),
                 ('kernel interne', 'feign.kernel.url'), ('referentiel interne', 'feign.referentiel.url')]:
    h, p = hote_port(propriete(cle))
    if h:
        CIBLES.append((nom, h, p))
CIBLES += [('passerelle arcep-dev', 'arcep-dev.picosoft.biz', 443),
           ('back local (IntelliJ)', 'localhost', 8080),
           ('front local (npm run start:local)', 'localhost.picosoft.biz', 4200),
           ('serveur des modeles (kernel/servir.py)', '127.0.0.1', 8765)]

for nom, h, p in CIBLES:
    s = socket.socket()
    s.settimeout(4)
    try:
        s.connect((h, p))
        etat = 'repond'
    except Exception as e:
        etat = 'NE REPOND PAS (' + type(e).__name__ + ')'
    finally:
        s.close()
    print(f'{nom:42} {h}:{p:<6} {etat}')

# Le referentiel se lit sans jeton par la passerelle : de quoi verifier que l'API elle-meme repond.
try:
    with urllib.request.urlopen('https://arcep-dev.picosoft.biz/referentiel/api/parametres'
                                '?type.equals=CODE_COMPTABLE&size=1', timeout=10) as r:
        print(f'{"API referentiel (passerelle)":42} HTTP {r.status}')
except Exception as e:
    print(f'{"API referentiel (passerelle)":42} ECHEC {e}')
