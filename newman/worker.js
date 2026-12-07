// Newman Android launcher. Deploy as a module Worker; enable Cloudflare Access first.
// Secrets: GITHUB_DISPATCH_TOKEN (repository Actions: read/write).
// Variable: ALLOWED_EMAIL (one authorised user).
const repo = "Lukesworld/Newman-Terminal";
const workflow = "newman-wake.yml";
const target = "https://newman-android.newmanventures.io/vnc.html?autoconnect=true&resize=scale";
const base = "https://api.github.com/repos/" + repo + "/actions";
const noStore = {"Cache-Control":"no-store","X-Content-Type-Options":"nosniff"};
function json(data, status=200) {
  return Response.json(data, {status, headers:noStore});
}
async function gh(env, path, method="GET", data) {
  return fetch(base + path, {
    method, redirect:"error",
    headers:{"Authorization":"Bearer " + env.GITHUB_DISPATCH_TOKEN,
      "Accept":"application/vnd.github+json","User-Agent":"Newman-Android-Launcher",
      "X-GitHub-Api-Version":"2026-03-10","Content-Type":"application/json"},
    body:data ? JSON.stringify(data) : undefined
  });
}
function page() {
  const nonce = crypto.randomUUID();
  const html = `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Newman Android</title><style nonce="${nonce}">
body{margin:0;background:#101418;color:#e5edf4;font:16px system-ui;min-height:100vh;display:grid;place-items:center}
main{max-width:420px;padding:32px}h1{font-size:32px;margin:0 0 12px}p{line-height:1.5;color:#b7c7d6}
button,a{font:inherit;color:#9fc9ff}button{background:#253449;border:1px solid #57718d;border-radius:8px;padding:12px 20px;cursor:pointer}
small{display:block;color:#9caec0;margin-top:24px}</style></head>
<body><main><h1>Newman Android</h1><p id="status" role="status">Preparing your private Android session…</p>
<button id="retry" hidden>Try again</button><p><a href="${target}">Open existing session</a></p>
<small>Compute starts on demand. No idle heartbeat.</small></main>
<script nonce="${nonce}">
const status=document.getElementById("status"),retry=document.getElementById("retry");
let running=false;
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function request(path,init){const r=await fetch(path,{cache:"no-store",...init}); const j=await r.json(); if(!r.ok)throw Error(j.error||"Request failed"); return j;}
async function start(){if(running)return;running=true;retry.hidden=true;try{
status.textContent="Requesting startup…";
const job=await request("/api/start",{method:"POST",headers:{"Content-Type":"application/json"},body:"{}"});
for(let i=0;i<100;i++){
const state=await request("/api/status?id="+encodeURIComponent(job.id));
if(state.status==="completed"){
if(state.conclusion==="success"){status.textContent="Android ready. Opening your session…";location.replace("${target}");return;}
throw Error("Startup ended: "+state.conclusion+". Check the GitHub Actions log.");
}
status.textContent="Starting Android and restoring remote display… ("+state.status+")";
await delay(8000);
}
throw Error("Startup has not finished. Check GitHub Actions or try again.");
}catch(e){status.textContent=e.message;retry.hidden=false;}finally{running=false;}}
retry.addEventListener("click",start);
if(document.visibilityState==="visible")start();else document.addEventListener("visibilitychange",()=>{if(document.visibilityState==="visible")start();},{once:true});
</script></body></html>`;
  return new Response(html,{headers:{...noStore,"Content-Type":"text/html; charset=utf-8",
    "Content-Security-Policy":"default-src 'none'; script-src 'nonce-"+nonce+"'; style-src 'nonce-"+nonce+"'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'",
    "Referrer-Policy":"no-referrer"}});
}
export default {
  async fetch(request,env,ctx){
    try {
      // Fail closed if Access is not configured or no matching email is authenticated.
      if(!ctx.access || !env.ALLOWED_EMAIL)return json({error:"Access required"},403);
      const identity=await ctx.access.getIdentity();
      if(!identity?.email || identity.email.toLowerCase()!==env.ALLOWED_EMAIL.trim().toLowerCase())return json({error:"Access denied"},403);
      const url=new URL(request.url);
      if(request.method==="GET" && url.pathname==="/")return page();
      if(!env.GITHUB_DISPATCH_TOKEN)return json({error:"Launcher secret not configured"},503);
      if(request.method==="POST" && url.pathname==="/api/start"){
        if(request.headers.get("Origin")!==url.origin)return json({error:"Invalid request origin"},403);
        // Reuse an active startup when possible. Workflow concurrency also serialises requests.
        const list=await gh(env,"/workflows/"+workflow+"/runs?event=workflow_dispatch&per_page=10");
        if(!list.ok)return json({error:"GitHub workflow lookup failed ("+list.status+")"},502);
        const active=(await list.json()).workflow_runs.find(r=>["queued","in_progress","waiting","requested","pending"].includes(r.status));
        if(active)return json({id:active.id});
        const dispatch=await gh(env,"/workflows/"+workflow+"/dispatches","POST",{ref:"main"});
        if(!dispatch.ok)return json({error:"GitHub startup dispatch failed ("+dispatch.status+")"},502);
        const result=await dispatch.json();
        if(!result.workflow_run_id)return json({error:"GitHub did not return a run ID"},502);
        return json({id:result.workflow_run_id});
      }
      if(request.method==="GET" && url.pathname==="/api/status"){
        const id=url.searchParams.get("id")||"";
        if(!/^\d{1,20}$/.test(id))return json({error:"Invalid run ID"},400);
        const response=await gh(env,"/runs/"+id);
        if(!response.ok)return json({error:"Workflow status unavailable ("+response.status+")"},502);
        const run=await response.json();
        if(!String(run.path||"").startsWith(".github/workflows/"+workflow))return json({error:"Unknown startup run"},404);
        return json({status:run.status,conclusion:run.conclusion});
      }
      return json({error:"Not found"},404);
    }catch(e){return json({error:"Launcher request failed; check Worker logs and configuration"},502);}
  }
};
