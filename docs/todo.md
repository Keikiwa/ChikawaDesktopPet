bug: app内摸头, 松开手回弹时会播放第二段音效, 而悬浮窗版本回弹时不会
需求: 1.加背景图壁纸`app\assets\wall-papper(出处: 小红书https://www.xiaohongshu.com/explore/67b95d9a000000000e007dc1?xsec_token=ABcwTrjtiZWTbZzfXU9r6sf-LrWK4Gn8JmnJVWFXSbdII=&xsec_source=pc_search&source=web_explore_feed)`(要适配9:16手机和稍长一点的手机), 加一个按钮, 按了之后底部弹出一个可以横向滚动选择壁纸的面板, (类似轮盘, 中间指向当前选中的壁纸, 用户只需要拨动轮盘, 壁纸会自动更新, 中间指向哪个就是哪个)
可调透明度, 透明度为0时就是当前的无壁纸的样子
2.悬浮窗的初始大小（140dp）或挤压音量也需要调, 因此直接加一个设置面板吧, 你再分析一下还有哪些东西可能需要配置?
这么多按钮(3+这轮的2个, 5个了), 如何布局? 再以同样的方式硬堆两个貌似也不是问题, 保持现状? 
先不写代码, 回答我的问题