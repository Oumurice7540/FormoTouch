const fs=require('node:fs'),assert=require('node:assert/strict')
const html=fs.readFileSync('output/Practice.html','utf8')
const keys=Array.from(html.split('</main>')[0].matchAll(/<button>(.*?)<\/button>/g),m=>({textContent:m[1]}))
const nodes=Object.fromEntries([...html.matchAll(/id="(\w+)"/g)].map(m=>[m[1],{}]))
nodes.goal.value='快洗';nodes.group.value='D 完整導引'
const document={
 getElementById:id=>nodes[id],
 querySelectorAll:()=>keys,
 querySelector:()=>({getBoundingClientRect:()=>({left:50,top:100,width:200,height:200})})
}
const rows=new Function('document',html.split('<script>')[1].split('</script>')[0]+';return rows')(document)
assert.equal(keys.length,6)
const click={detail:1,clientX:200,clientY:150}
keys[0].onclick(click)
assert.equal(rows.length,1)
nodes.go.onclick();keys[1].onclick(click);keys[2].onclick(click)
assert.equal(rows.length,2)
assert.equal(rows[1][4],1)
assert.deepEqual(rows[1].slice(6),[0.75,0.25])
nodes.go.onclick();keys[2].onclick(click)
assert.equal(rows[2][4],0)
nodes.go.onclick();nodes.reset.onclick()
assert.equal(rows[3][3],'abort')
assert.equal(nodes.status.textContent,'目前待機')
console.log('Practice logic PASS')
