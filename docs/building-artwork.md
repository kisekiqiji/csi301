# 楼栋线稿素材

楼栋选择页使用用户提供的 13 张建筑线稿。文件名根据用户提供的带文件名缩略图截图确认，原始 PNG 原样保存在 `app/src/main/assets/buildings/`，不改写原始图片。

| 原图文件 | 对应现有楼栋代码 |
| --- | --- |
| AS.png | Film and Creative Technology Building（AS） |
| BS.png | BS |
| CB.png | CB（Central Building） |
| DB.png | Design Building（DB） |
| EB.png | EB |
| EE.png | EE |
| ES.png | Emerging and Interdisciplinary Science Building（ES） |
| FB.png | FB |
| HS.png | Humanities and Social Sciences Building（HS） |
| IA.png | IA，现有目录尚未包含 |
| IR.png | IR，现有目录尚未包含 |
| MA-MB.png | MA、MB 共用 |
| SA-SD.png | SA、SB、SC、SD 共用 |

现有楼栋的中英文全称参照[学校 2026 年 3 月 SIP 校园图](https://www.xjtlu.edu.cn/wp-content/uploads/2026/03/XJTLU-SIP-Campus-Map-March2026-v2.pdf)。目录中的 15 栋楼均有对应线稿；IA 和 IR 的素材暂未用于楼栋入口。

`buildings/artwork.json` 记录建筑主体的像素区域。`BuildingArtwork` 在后台只解码该区域的小图，使用 8 MiB 内存缓存，并在显示时保留原图透明度、将线条映射为卡片的深绿色。源图片文件保持不变。卡片中的图区统一为可用宽度 × 80dp，等比例居中，不拉伸建筑。

每次绑定都先恢复通用图标并清除旧滤镜，再加载当前楼栋的线稿。异步回调检查当前绑定的素材标识，防止快速滚动和 RecyclerView 复用时显示上一个楼栋的图片。素材缺失或读取失败时保留通用图标。

CB、EB 两张线稿的裁剪区域按透明通道的外接矩形计算，左右各留 16px 余量，与其余素材一致：CB 为 `[160, 415, 1893, 1676]`（原图 2048×2048），EB 为 `[247, 290, 1291, 1234]`（原图 1536×1536）。
