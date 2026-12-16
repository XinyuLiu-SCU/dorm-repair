const http=require('http');
const server=http.createServer((req,res)=>{
 if(!req.url.startsWith('/api/v2/')){res.writeHead(404);return res.end('Not found')}
 const upstream=http.request({host:'127.0.0.1',port:18081,path:req.url,method:req.method,headers:{...req.headers,host:'127.0.0.1:18081'}},r=>{res.writeHead(r.statusCode,r.headers);r.pipe(res)});
 upstream.on('error',()=>{if(!res.headersSent)res.writeHead(502);res.end('Local backend unavailable')});
 req.pipe(upstream);
});
server.listen(18082,'YOUR_LAN_IP',()=>console.log('LAN debugging proxy ready'));
