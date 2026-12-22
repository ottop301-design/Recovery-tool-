import subprocess,pathlib,tempfile,hashlib,json
s=pathlib.Path('index.html').read_text()
assert hashlib.sha256(s.encode()).hexdigest()==json.load(open('version.json'))['sha256']
test="""<script>
try{
function verify(v,msg){if(!v)throw Error(msg)}
document.querySelector('#catalogList input').click();$('onboardForm').requestSubmit();
go('mindset');like(1);verify(state.likes.includes(1),'like');
go('training');openSport(state.sports[0].id);document.getElementById('newGym').click();
let form=$('dlgForm');form.elements.namedItem('name').value='Gym';form.elements.move.value='Dips';form.elements.sets.value=2;
form.querySelectorAll('[name=day]')[0].click();form.querySelectorAll('[name=day]')[6].click();
form.querySelector('.clock').click();let wheels=$('pickerTime').querySelectorAll('.wheel');wheels[0].children[1].click();wheels[1].children[3].click();$('pickerTime').querySelector('.primary').click();form.elements.auto.click();form.requestSubmit();
let p=state.plans[0];verify(p.days.length===2&&p.work[0].rest===75,'wheel');
p.days.push(weekday(today()));go('today');verify(document.querySelector('.routine').textContent.includes('Dips'),'today');document.querySelector('.focus .primary').click();let inputs=$('live').querySelectorAll('input');inputs[0].value=60;inputs[1].value=8;inputs[2].click();verify(state.live.end>Date.now(),'timer');go('today');verify(!$('resume').hidden,'resume');go('live');finishGym();$('dlgForm').elements.rpe.value=7;$('dlgForm').requestSubmit();verify(state.logs.length===1&&!state.live,'save');go('training');openSport(p.sportId);go('calendar');go('sleep');go('recovery');go('settings');
let x=JSON.parse(localStorage.getItem(STORAGE));verify(validBackup(x)&&validExtras(x),'backup');document.body.textContent='APP_TEST_OK'
}catch(e){document.body.textContent='FAIL '+e.stack}
</script>"""
with tempfile.TemporaryDirectory() as d:
 p=pathlib.Path(d)/'check.html';p.write_text(s.replace('</body>',test+'</body>'))
 out=subprocess.check_output(['google-chrome','--headless','--disable-gpu','--no-sandbox','--dump-dom',p.as_uri()],timeout=35).decode()
 print(out[-350:]);assert '<body>APP_TEST_OK' in out
