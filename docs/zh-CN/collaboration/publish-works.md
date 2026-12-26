# 发布作品与管理文件

[协作概览](use-collaboration.md)

在 `/works` 选择或新建作品，再点击「编辑当前内容」。编辑权限核验通过后自动恢复当前账号的有效[本地草稿](../community-workspace.md#此设备上的本地草稿)，云端内容只有在手动保存后才改变。正文新增图片先本地暂存；从作品文件库直接上传仍立即入库。点击「保存内容」后，另行检查正文、可见性和附件并明确发布。项目作品按项目规则决定谁能读取和管理；个人作品独立设置可见性和访客准入。

当前项目成员可以管理自己创建的项目作品；负责人和在任且有资格的管理员也能日常管理项目作品。如果收到作者邀请，「我的署名与邀请」会先读取精确邀请，并说明是否包含文字、封面和附件协作。只有明确同意且同一次项目成员关系仍有效才可编辑；协作不授发布、删除草稿或邀请权。管理者可对原作者点「请求确认协作权限」，不替换原署名。署名或成员关系变化后不可沿用旧确认。

使用 API 时遵循相同权限和版本边界：

1. 通过 `POST /api/v1/works` 创建草稿，选择正确的所有者类型和项目 ID（个人作品为 null）。读取 `GET /api/v1/works/{w}` 和 `GET /api/v1/works/{w}/authority`。用当前作品版本和 ETag 通过 `PUT /api/v1/works/{w}/content` 更新正文。这里只保存当前内容，不是历史版本库。
2. 通过 `POST /api/v1/works/{w}/files` 上传原始 `application/octet-stream`，携必需的 `fileName`、`size`、`confirmed=true` 查询参数和原幂等键。上传成功后文件起初未使用，不是公开文件。通过 `GET /api/v1/works/{w}/files?view=MANAGEMENT` 查库存，经 `POST /api/v1/works/{w}/file-uses` 设置下载或封面用途，按规则在正文引用内嵌图片。不要把私有清单地址当作公开文件分享。
3. 设置适用的可见性，再通过 `PUT /api/v1/works/{w}/lifecycle` 执行 `PUBLISH`。读取状态，并以有相应权限的读者核对可见内容及文件访问。署名请求另用 `POST /api/v1/works/{w}/attribution-requests`；待同意不是已接受署名。
4. 取消发布或归档使用对应生命周期动作。永久删除有独立请求和状态；隐藏内容不等于擦除文件数据。

使用各接口要求的作品版本或文件版本以及适用确认、CSRF。冲突后重读；写入响应丢失时，携原键查 `GET /api/v1/me/work-operations/by-key`，不要直接重新上传或发布。

## 相关契约

- [作品管理](../../../specs/zh-CN/collaboration/work-management.md)
