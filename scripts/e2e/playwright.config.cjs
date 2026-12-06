const {defineConfig}=require('@playwright/test');
module.exports=defineConfig({testDir:'.',testMatch:'*.spec.cjs',workers:1,timeout:75000,use:{baseURL:process.env.GE_BASE_URL||'http://localhost:8080',headless:true,viewport:{width:1440,height:1000},trace:'retain-on-failure'},reporter:'list'});
