package br.com.forjaapk;

import java.util.ArrayList;
import java.util.List;

/** Modelos prontos: viram um projeto editável com um toque. */
final class Templates {

    static final class Template {
        final String name;
        final String description;
        final String emoji;
        final String color;
        final String html;

        Template(String name, String description, String emoji, String color, String html) {
            this.name = name;
            this.description = description;
            this.emoji = emoji;
            this.color = color;
            this.html = html;
        }
    }

    private Templates() {}

    static List<Template> all() {
        List<Template> list = new ArrayList<>();
        list.add(new Template("Lista de Tarefas", "Tarefas salvas no aparelho", "✅", "#00B8A9", TODO));
        list.add(new Template("Calculadora", "Calculadora completa e rápida", "🧮", "#5B3DF5", CALC));
        list.add(new Template("Cronômetro", "Tempo, voltas e recorde", "⏱️", "#FF6B6B", TIMER));
        list.add(new Template("Jogo da Memória", "Ache os pares no menor tempo", "🧠", "#EB4D8B", MEMORY));
        list.add(new Template("Bloco de Notas", "Notas salvas automaticamente", "📝", "#FFB020", NOTES));
        list.add(new Template("Minha Página", "Apresentação pessoal editável", "🌟", "#2D9CDB", LANDING));
        return list;
    }

    static String starterHtml(String appName) {
        return "<!doctype html>\n<html lang=\"pt-BR\">\n<head>\n<meta charset=\"utf-8\">\n"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
                + "<title>" + appName + "</title>\n<style>\n"
                + "body{font-family:system-ui,sans-serif;background:#f4f1ff;color:#17122b;"
                + "margin:0;display:grid;place-items:center;min-height:100vh;text-align:center;padding:24px}\n"
                + "h1{font-size:32px} button{background:#5b3df5;color:#fff;border:0;border-radius:14px;"
                + "padding:14px 24px;font-size:17px;font-weight:700}\n</style>\n</head>\n<body>\n"
                + "<main>\n<h1>" + appName + "</h1>\n<p>Edite este código na Forja de APK e gere seu app.</p>\n"
                + "<button onclick=\"this.textContent='Funcionou! 🎉'\">Toque aqui</button>\n"
                + "</main>\n</body>\n</html>\n";
    }

    private static final String HEAD = "<!doctype html><html lang=\"pt-BR\"><head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">";

    private static final String TODO = HEAD + "<title>Lista de Tarefas</title><style>"
            + "*{box-sizing:border-box}body{margin:0;font-family:system-ui,sans-serif;background:#eefaf8;color:#123}"
            + "header{background:#00b8a9;color:#fff;padding:28px 20px}h1{margin:0;font-size:28px}"
            + "main{padding:18px;max-width:560px;margin:auto}form{display:flex;gap:10px}"
            + "input{flex:1;padding:14px;border:2px solid #cdeee9;border-radius:14px;font-size:16px}"
            + "button{border:0;border-radius:14px;padding:14px 18px;background:#00b8a9;color:#fff;font-weight:700;font-size:16px}"
            + "ul{list-style:none;padding:0}li{background:#fff;border-radius:14px;padding:14px;margin:10px 0;"
            + "display:flex;align-items:center;gap:12px;box-shadow:0 2px 8px #0001}"
            + "li.done span{text-decoration:line-through;opacity:.5}li span{flex:1}"
            + ".del{background:#ffe3e3;color:#c0392b;padding:8px 12px}.check{width:26px;height:26px;border-radius:8px;"
            + "border:2px solid #00b8a9;background:#fff;color:#00b8a9;padding:0}"
            + "</style></head><body><header><h1>✅ Minhas Tarefas</h1><p id=\"resumo\"></p></header>"
            + "<main><form id=\"f\"><input id=\"t\" placeholder=\"Nova tarefa...\" autocomplete=\"off\">"
            + "<button>Adicionar</button></form><ul id=\"lista\"></ul></main><script>"
            + "let tarefas=JSON.parse(localStorage.getItem('tarefas')||'[]');"
            + "const lista=document.getElementById('lista'),resumo=document.getElementById('resumo');"
            + "function salvar(){localStorage.setItem('tarefas',JSON.stringify(tarefas));desenhar()}"
            + "function desenhar(){lista.innerHTML='';const feitas=tarefas.filter(t=>t.feita).length;"
            + "resumo.textContent=tarefas.length?feitas+' de '+tarefas.length+' concluídas':'Nenhuma tarefa ainda';"
            + "tarefas.forEach((t,i)=>{const li=document.createElement('li');li.className=t.feita?'done':'';"
            + "li.innerHTML='<button class=\"check\">'+(t.feita?'✓':'')+'</button><span></span><button class=\"del\">Excluir</button>';"
            + "li.querySelector('span').textContent=t.texto;"
            + "li.querySelector('.check').onclick=()=>{t.feita=!t.feita;salvar()};"
            + "li.querySelector('.del').onclick=()=>{tarefas.splice(i,1);salvar()};lista.appendChild(li)})}"
            + "document.getElementById('f').onsubmit=e=>{e.preventDefault();const v=document.getElementById('t');"
            + "if(!v.value.trim())return;tarefas.unshift({texto:v.value.trim(),feita:false});v.value='';salvar()};"
            + "desenhar();</script></body></html>";

    private static final String CALC = HEAD + "<title>Calculadora</title><style>"
            + "*{box-sizing:border-box}body{margin:0;font-family:system-ui,sans-serif;background:#17122b;color:#fff;"
            + "display:grid;place-items:center;min-height:100vh;padding:18px}"
            + ".calc{width:100%;max-width:380px}#visor{background:#23203a;border-radius:18px;padding:24px;"
            + "font-size:42px;text-align:right;min-height:96px;word-break:break-all;margin-bottom:14px}"
            + ".grid{display:grid;grid-template-columns:repeat(4,1fr);gap:10px}"
            + "button{border:0;border-radius:16px;padding:20px 0;font-size:22px;font-weight:700;background:#2c2850;color:#fff}"
            + "button:active{transform:scale(.96)}.op{background:#5b3df5}.igual{background:#00b8a9;grid-row:span 2}"
            + ".limpar{background:#ff6b6b}</style></head><body><div class=\"calc\"><div id=\"visor\">0</div>"
            + "<div class=\"grid\" id=\"grid\"></div></div><script>"
            + "let expr='';const visor=document.getElementById('visor');"
            + "const teclas=['C','(',')','÷','7','8','9','×','4','5','6','−','1','2','3','+','0','.','⌫','='];"
            + "teclas.forEach(t=>{const b=document.createElement('button');b.textContent=t;"
            + "if('÷×−+()'.includes(t))b.className='op';if(t==='C')b.className='limpar';if(t==='=')b.className='igual';"
            + "b.onclick=()=>{if(t==='C')expr='';else if(t==='⌫')expr=expr.slice(0,-1);"
            + "else if(t==='='){try{const r=Function('return ('+expr.replace(/÷/g,'/').replace(/×/g,'*').replace(/−/g,'-')+')')();"
            + "expr=String(Math.round(r*1e10)/1e10)}catch(e){expr='Erro'}}else expr+=t;"
            + "visor.textContent=expr||'0'};document.getElementById('grid').appendChild(b)});"
            + "</script></body></html>";

    private static final String TIMER = HEAD + "<title>Cronômetro</title><style>"
            + "body{margin:0;font-family:system-ui,sans-serif;background:#fff5f5;color:#2b1212;text-align:center;padding:28px 18px}"
            + "h1{font-size:26px}#tempo{font-size:64px;font-weight:800;font-variant-numeric:tabular-nums;margin:26px 0}"
            + "button{border:0;border-radius:16px;padding:16px 26px;font-size:18px;font-weight:700;margin:6px}"
            + "#iniciar{background:#ff6b6b;color:#fff}#volta{background:#ffe3e3}#zerar{background:#eee}"
            + "ul{list-style:none;padding:0;max-width:420px;margin:24px auto}li{background:#fff;border-radius:12px;"
            + "padding:12px;margin:8px 0;display:flex;justify-content:space-between;box-shadow:0 2px 8px #0001}"
            + "</style></head><body><h1>⏱️ Cronômetro</h1><div id=\"tempo\">00:00,00</div>"
            + "<button id=\"iniciar\">Iniciar</button><button id=\"volta\">Volta</button><button id=\"zerar\">Zerar</button>"
            + "<ul id=\"voltas\"></ul><script>"
            + "let inicio=0,acumulado=0,rodando=false,quadro,n=0;"
            + "const tempo=document.getElementById('tempo');"
            + "function fmt(ms){const m=Math.floor(ms/60000),s=Math.floor(ms%60000/1000),c=Math.floor(ms%1000/10);"
            + "return String(m).padStart(2,'0')+':'+String(s).padStart(2,'0')+','+String(c).padStart(2,'0')}"
            + "function tick(){tempo.textContent=fmt(acumulado+Date.now()-inicio);quadro=requestAnimationFrame(tick)}"
            + "document.getElementById('iniciar').onclick=e=>{if(rodando){acumulado+=Date.now()-inicio;"
            + "cancelAnimationFrame(quadro);rodando=false;e.target.textContent='Continuar'}"
            + "else{inicio=Date.now();rodando=true;tick();e.target.textContent='Pausar'}};"
            + "document.getElementById('volta').onclick=()=>{const atual=rodando?acumulado+Date.now()-inicio:acumulado;"
            + "if(!atual)return;const li=document.createElement('li');"
            + "li.innerHTML='<span>Volta '+(++n)+'</span><b>'+fmt(atual)+'</b>';"
            + "document.getElementById('voltas').prepend(li)};"
            + "document.getElementById('zerar').onclick=()=>{acumulado=0;n=0;rodando=false;"
            + "cancelAnimationFrame(quadro);tempo.textContent='00:00,00';"
            + "document.getElementById('voltas').innerHTML='';document.getElementById('iniciar').textContent='Iniciar'};"
            + "</script></body></html>";

    private static final String MEMORY = HEAD + "<title>Jogo da Memória</title><style>"
            + "body{margin:0;font-family:system-ui,sans-serif;background:#fdf2f8;color:#3b1030;text-align:center;padding:22px 14px}"
            + "h1{margin:4px}#info{font-size:17px;margin:10px}.grid{display:grid;grid-template-columns:repeat(4,1fr);"
            + "gap:10px;max-width:430px;margin:16px auto}.carta{aspect-ratio:1;border:0;border-radius:16px;"
            + "background:#eb4d8b;color:#fff;font-size:34px;transition:transform .25s}.carta.aberta{background:#fff;"
            + "box-shadow:0 3px 10px #0002;transform:rotateY(180deg)}.carta.certa{background:#d3f8df}"
            + "#novo{background:#eb4d8b;color:#fff;border:0;border-radius:14px;padding:14px 26px;font-size:17px;font-weight:700}"
            + "</style></head><body><h1>🧠 Jogo da Memória</h1><div id=\"info\"></div>"
            + "<div class=\"grid\" id=\"grid\"></div><button id=\"novo\">Novo jogo</button><script>"
            + "const emojis=['🚀','🎸','🍕','⚽','🌸','🐶','🎮','🍓'];let abertas=[],certas=0,movimentos=0,inicio;"
            + "const grid=document.getElementById('grid'),info=document.getElementById('info');"
            + "function novo(){certas=0;movimentos=0;abertas=[];inicio=Date.now();grid.innerHTML='';"
            + "info.textContent='Ache os 8 pares!';"
            + "[...emojis,...emojis].sort(()=>Math.random()-.5).forEach(e=>{const b=document.createElement('button');"
            + "b.className='carta';b.textContent='?';b.dataset.emoji=e;b.onclick=()=>virar(b);grid.appendChild(b)})}"
            + "function virar(b){if(b.classList.contains('aberta')||abertas.length===2)return;"
            + "b.classList.add('aberta');b.textContent=b.dataset.emoji;abertas.push(b);"
            + "if(abertas.length===2){movimentos++;const[a,c]=abertas;"
            + "if(a.dataset.emoji===c.dataset.emoji){a.classList.add('certa');c.classList.add('certa');"
            + "abertas=[];certas++;if(certas===8)info.textContent='🎉 Você venceu em '+movimentos+' movimentos e '"
            + "+Math.round((Date.now()-inicio)/1000)+' segundos!';else info.textContent=certas+' de 8 pares'}"
            + "else setTimeout(()=>{a.classList.remove('aberta');c.classList.remove('aberta');"
            + "a.textContent='?';c.textContent='?';abertas=[]},750)}}"
            + "document.getElementById('novo').onclick=novo;novo();</script></body></html>";

    private static final String NOTES = HEAD + "<title>Bloco de Notas</title><style>"
            + "*{box-sizing:border-box}body{margin:0;font-family:system-ui,sans-serif;background:#fffaf0;color:#2b2108}"
            + "header{background:#ffb020;padding:24px 20px;color:#fff}h1{margin:0}"
            + "main{padding:16px;max-width:640px;margin:auto}textarea{width:100%;min-height:55vh;border:2px solid #ffe1a8;"
            + "border-radius:16px;padding:16px;font-size:17px;line-height:1.5;resize:vertical}"
            + "#status{color:#8a6d1f;margin-top:10px}</style></head><body>"
            + "<header><h1>📝 Minhas Notas</h1></header><main>"
            + "<textarea id=\"nota\" placeholder=\"Escreva aqui... salva sozinho.\"></textarea>"
            + "<p id=\"status\"></p></main><script>"
            + "const nota=document.getElementById('nota'),status=document.getElementById('status');"
            + "nota.value=localStorage.getItem('nota')||'';"
            + "nota.oninput=()=>{localStorage.setItem('nota',nota.value);"
            + "status.textContent='Salvo às '+new Date().toLocaleTimeString('pt-BR')+' • '+nota.value.length+' caracteres'};"
            + "status.textContent=nota.value.length+' caracteres';</script></body></html>";

    private static final String LANDING = HEAD + "<title>Minha Página</title><style>"
            + "body{margin:0;font-family:system-ui,sans-serif;color:#10233b}"
            + ".hero{background:linear-gradient(135deg,#2d9cdb,#5b3df5);color:#fff;padding:56px 24px;text-align:center}"
            + ".foto{width:110px;height:110px;border-radius:50%;background:#ffffff33;display:grid;place-items:center;"
            + "font-size:52px;margin:0 auto 16px}h1{margin:0;font-size:34px}.hero p{opacity:.92;font-size:18px}"
            + "main{padding:24px;max-width:620px;margin:auto}.card{background:#f2f7fd;border-radius:16px;padding:18px;margin:14px 0}"
            + "a.botao{display:block;text-align:center;background:#2d9cdb;color:#fff;text-decoration:none;"
            + "padding:16px;border-radius:14px;font-weight:700;font-size:17px;margin:12px 0}"
            + "</style></head><body><section class=\"hero\"><div class=\"foto\">🌟</div>"
            + "<h1>Seu Nome Aqui</h1><p>Uma frase sobre você ou seu negócio.</p></section><main>"
            + "<div class=\"card\"><h2>Sobre</h2><p>Edite este texto no código do app e conte sua história.</p></div>"
            + "<div class=\"card\"><h2>Serviços</h2><p>• Serviço um<br>• Serviço dois<br>• Serviço três</p></div>"
            + "<a class=\"botao\" href=\"https://wa.me/5500000000000\">Chamar no WhatsApp</a>"
            + "<a class=\"botao\" href=\"mailto:voce@email.com\">Enviar e-mail</a>"
            + "</main></body></html>";
}
