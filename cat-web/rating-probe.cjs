const fs=require('fs');
const {createClient}=require('./client-setup.cjs');
const {Api}=require('teleproto');
(async()=>{
 const c=createClient(fs.readFileSync('./session.txt','utf8').trim());
 await c.connect();
 const r=await c.invoke(new Api.users.GetFullUser({id:new Api.InputUserSelf()}));
 const fu=r.fullUser;
 console.log('rating',fu.starsRating ? JSON.stringify(fu.starsRating) : 'none');
 await c.disconnect();process.exit(0);
})();
