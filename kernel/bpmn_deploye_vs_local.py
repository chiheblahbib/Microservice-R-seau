# Lecture seule : pour chaque BPMN de src/main/resources/processes, la derniere version deployee dans
# Flowable (base ARCEP-DEV), le nom de son deploiement (SpringBootAutoDeployment = ce back ; un autre nom
# = l'editeur BPM du kernel, donc l'administrateur), et la comparaison avec le fichier local.
#
# A lancer AVANT tout redemarrage du back : l'auto-deploiement de Spring Boot redeploie le dossier
# processes/ des qu'un fichier differe, et ecraserait sans bruit une version posee par l'administrateur.
#   python -I kernel/bpmn_deploye_vs_local.py
import io, os, re, sys
import psycopg2

sys.stdout.reconfigure(encoding='utf-8', errors='replace')
DEPOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
props = io.open(os.path.join(DEPOT, r'src\main\resources\application-dev.properties'), encoding='utf-8').read()


def p(k):
    return re.search(r'^' + re.escape(k) + r'=(.*)$', props, re.M).group(1).strip()


m = re.match(r'jdbc:postgresql://([^:/]+):(\d+)/(.+)', p('spring.datasource.flowable.url'))
try:
    cx = psycopg2.connect(host=m.group(1), port=m.group(2), dbname=m.group(3), connect_timeout=8,
                          user=p('spring.datasource.flowable.username'), password=p('spring.datasource.flowable.password'))
except psycopg2.OperationalError as e:
    sys.exit(f'Base {m.group(1)}:{m.group(2)} injoignable : etre sur le reseau ARCEP (ou en VPN). {str(e).strip()[:160]}')
cx.set_session(readonly=True)
cur = cx.cursor()
PROC = os.path.join(DEPOT, r'src\main\resources\processes')
identiques, differents, alertes = 0, [], []
for f in sorted(os.listdir(PROC)):
    local = io.open(os.path.join(PROC, f), encoding='utf-8').read()
    key = re.search(r'<process[^>]*\bid="([^"]+)"', local).group(1)
    cur.execute("""select d.version_, dep.name_, dep.deploy_time_, b.bytes_
                   from act_re_procdef d join act_re_deployment dep on dep.id_ = d.deployment_id_
                   join act_ge_bytearray b on b.deployment_id_ = d.deployment_id_ and b.name_ = d.resource_name_
                   where d.key_ = %s order by d.version_ desc limit 2""", (key,))
    rows = cur.fetchall()
    if not rows:
        print(f'{key:28} jamais deploye')
        differents.append(key)
        continue
    v, nom, t, b = rows[0]
    dep = bytes(b).decode('utf-8', 'replace')
    same = dep.replace('\r\n', '\n') == local.replace('\r\n', '\n')
    prec = f' (v{rows[1][0]} {rows[1][1]})' if len(rows) > 1 else ''
    print(f'{key:28} v{v:<3} {str(t)[:16]} {nom:28} {"IDENTIQUE" if same else "different du local"}{prec}')
    if same:
        identiques += 1
    else:
        differents.append(key)
        if nom != 'SpringBootAutoDeployment':
            alertes.append(key)

print()
print(f'{identiques} identique(s), {len(differents)} different(s) : {", ".join(differents) or "aucun"}')
if alertes:
    print('ATTENTION : derniere version posee par l\'editeur du kernel, et differente du local :', ', '.join(alertes))
    print('Ne pas redemarrer le back avant d\'avoir repris ces versions dans le depot.')
