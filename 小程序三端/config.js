function base(){
 const info=wx.getDeviceInfo?wx.getDeviceInfo():wx.getSystemInfoSync();
 return info.platform==='devtools'?'http://127.0.0.1:18081/api/v2':'http://YOUR_LAN_IP:18082/api/v2';
}
module.exports={base:base()};
