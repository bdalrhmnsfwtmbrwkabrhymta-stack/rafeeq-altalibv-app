import json, urllib.request, urllib.error, datetime, random, string
gs=json.load(open('app/google-services.json',encoding='utf-8'))
key=gs['client'][0]['api_key'][0]['current_key']
P='gen-lang-client-0819404609'
D='ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d'
stamp=datetime.datetime.now().strftime('%H%M%S')

def post(url,body,token=None):
    h={'Content-Type':'application/json'}
    if token: h['Authorization']='Bearer '+token
    req=urllib.request.Request(url,data=json.dumps(body).encode(),headers=h)
    try:
        with urllib.request.urlopen(req,timeout=40) as r: return r.status, json.loads(r.read().decode() or '{}')
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode() or '{}')

c,b=post('https://identitytoolkit.googleapis.com/v1/accounts:signUp?key='+key,
         {'email':'qa.m2.%s@example.com'%stamp,'password':'QaTest!%s'%stamp,'returnSecureToken':True})
tok=b['idToken']; uid=b['localId']
now=datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H:%M:%S.%fZ')

def commit(path, fields, label):
    url='https://firestore.googleapis.com/v1/projects/%s/databases/%s/documents:commit?key=%s'%(P,D,key)
    body={'writes':[{'update':{'name':'projects/%s/databases/%s/documents/%s'%(P,D,path),'fields':fields},'currentDocument':{'exists':False}}]}
    c,r=post(url,body,tok)
    print(label,'->',c)
    return c

def new_cohort():
    bid=''.join(random.choice(string.ascii_letters+string.digits) for _ in range(20))
    commit('cohorts/'+bid,{
     'cohortId':{'stringValue':bid},'title':{'stringValue':'دفعة'},'educationalStage':{'stringValue':'ثانوي'},
     'gradeYear':{'stringValue':'الصف الثالث الثانوي'},'creatorUid':{'stringValue':uid},
     'pinnedNotice':{'stringValue':''},'visibility':{'stringValue':'PUBLIC_COHORT'},
     'createdAt':{'timestampValue':now},'updatedAt':{'timestampValue':now}}, '  cohort')
    return bid

def member(bid, **over):
    m={'userId':{'stringValue':uid},'cohortId':{'stringValue':bid},
       'displayName':{'stringValue':'مشرف الدفعة'},'gradeYear':{'stringValue':'الصف الثالث الثانوي'},
       'role':{'stringValue':'SUPERVISOR'},'joinedAt':{'timestampValue':now}}
    m.update(over)
    return m

b1=new_cohort(); commit('cohorts/%s/members/%s'%(b1,uid), member(b1), 'members كامل role=SUPERVISOR')
b2=new_cohort(); m=member(b2); del m['role']; commit('cohorts/%s/members/%s'%(b2,uid), m, 'members بدون role')
b3=new_cohort(); commit('cohorts/%s/members/%s'%(b3,uid), member(b3, displayName={'stringValue':''}), 'members displayName فاضي')
b4=new_cohort(); commit('cohorts/%s/members/%s'%(b4,uid), member(b4, gradeYear={'stringValue':''}), 'members gradeYear فاضي')
b5=new_cohort(); commit('cohorts/%s/members/%s'%(b5,uid), member(b5, displayName={'stringValue':'x'*81}), 'members displayName ٨١ حرف')
b6=new_cohort(); commit('cohorts/%s/members/%s'%(b6,uid), member(b6, role={'stringValue':'STUDENT'}), 'members role=STUDENT (المفروض يرفض)')
