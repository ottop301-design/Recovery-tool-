import subprocess,pathlib,tempfile,hashlib,json
s=pathlib.Path('index.html').read_text()
assert hashlib.sha256(s.encode()).hexdigest()==json.load(open('version.json'))['sha256']
test=r"""<script>
try{
function verify(v,msg){if(!v)throw Error(msg)}
document.querySelector('#catalogList input').click();$('onboardForm').requestSubmit();
go('mindset');like(1);verify(state.likes.includes(1),'like');
go('training');openSport(state.sports[0].id);document.getElementById('newGym').click();
let form=$('dlgForm');form.elements.namedItem('name').value='Gym';form.elements.move.value='Dips';form.elements.sets.value=2;
form.querySelectorAll('[name=day]')[0].click();form.querySelectorAll('[name=day]')[6].click();
form.querySelector('.clock').click();let wheels=$('pickerTime').querySelectorAll('.wheel');wheels[0].children[1].click();wheels[1].children[3].click();$('pickerTime').querySelector('.primary').click();form.elements.auto.click();form.requestSubmit();
let p=state.plans[0];verify(p.days.length===2&&p.work[0].rest===75,'wheel');
p.days.push(weekday(today()));go('today');verify(!$('today').querySelector('.routine')&&$('today').querySelector('.focus h2').textContent==='Gym','compact');verify($('today').querySelector('.homeScore + .motto + .agenda'),'order');$('today').querySelector('.motto').click();verify(page==='mindset','quote');$('backStep').click();verify(page==='today','home');document.querySelector('.focus .primary').click();let inputs=$('live').querySelectorAll('input');inputs[0].value=60;inputs[1].value=8;inputs[2].click();verify(state.live.end>Date.now(),'timer');$('backStep').click();verify(page==='today'&&$('today').querySelector('.primary').textContent==='Fortsetzen','resume card');$('today').querySelector('.primary').click();verify(state.live.work[0].items[0].done,'progress');go('today');verify(!$('resume').hidden,'resume');go('live');finishGym();$('dlgForm').elements.rpe.value=7;$('dlgForm').requestSubmit();verify(state.logs.length===1&&!state.live,'save');go('training');openSport(p.sportId);selectTab(1);go('calendar');window.goBackInApp();verify(page==='training'&&activeSport===p.sportId&&gymTab===1,'restore gym');stepBack();verify(gymTab===0,'plans');go('sleep');go('recovery');go('settings');
let x=JSON.parse(localStorage.getItem(STORAGE));verify(validBackup(x)&&validExtras(x),'backup');go('training');openSport(p.sportId);$('importGym').click();$('notesText').value="🟢 TAG 1 – OBERKÖRPER (Brust Fokus)\nSchrägbankdrücken LH\n→ 2x 6–8\n→ 20 kg pro Seite\n⏱️ 2:30\nDips\n→ 2x 6–8\n→ Körpergewicht\nButterfly Maschine\n→ 2x 6–8\n→ 55–60 kg\nSeitheben Maschine 2x 6–8 55 kg\nRudern Kabel 2×6–8\nLatzug breit (Kontrolle) 2× 6–8\nBizeps Kabelturm L3 2x 6–8\nTrizeps Seilzug 2x 6–8\nTag 2 – Beine\nKniebeugen 3x10 62,5 kg\n";$('dlgForm').requestSubmit();verify($('sectionChoice').options.length===2&&$('notesReview').querySelectorAll('li').length===8,'preview');verify(state.plans.length===1,'no overwrite');$('dlgForm').requestSubmit();
setTimeout(()=>{let f=$('dlgForm');f.requestSubmit();let w=state.plans[1].work;verify(w.length===8&&w[0].rest===150&&w[0].kg===''&&w[0].rep==='6-8'&&w[3].kg==='55','import');let flex=state.plans[1];verify(!flex.days.length&&flex.date===null&&validBackup(state),'flex backup');for(let i=0;i<7;i++){let day=dateKey(addDays(dt(today()),i));verify(!dayPlans(day).includes(flex)&&!dayPlans(day).some(v=>v.id===flex.id),'calendar')}
verify(weekday('2026-12-22')===1&&weekday('2026-12-27')===6,'weekday');goGymTest();
function goGymTest(){let det=$('plan-'+flex.id);det.open=true;det.querySelectorAll('.openMove')[1].click();verify(state.live.idx===1&&$('live').querySelectorAll('.set input[type=checkbox]').length===2,'second move');$('live').querySelector('.set input[type=checkbox]').click();goGymList();verify($('plan-'+flex.id).open&&state.live.work[1].items[0].done&&!state.live.work[1].items[1].done,'separate');verify(state.logs.length===1,'no auto log');document.body.textContent='APP_TEST_OK'}},100)
}catch(e){document.body.textContent='FAIL '+e.stack}
</script>"""
with tempfile.TemporaryDirectory() as d:
 p=pathlib.Path(d)/'check.html';p.write_text(s.replace('</body>',test+'</body>'))
 out=subprocess.check_output(['google-chrome','--headless','--disable-gpu','--no-sandbox','--virtual-time-budget=500','--dump-dom',p.as_uri()],timeout=35).decode()
 print(out[-350:]);assert '>APP_TEST_OK</body>' in out
