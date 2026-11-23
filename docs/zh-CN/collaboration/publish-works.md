# 发布作品与管理文件

[English](../../collaboration/publish-works.md) · [协作概览](use-collaboration.md)

当前 Web 应用中，作品和文件操作仅通过 API 提供。以有权的个人所有者或项目作品管理者身份使用本人 LAS LOG 会话。项目作品依项目策略决定阅读和管理权限；个人作品有独立可见性和访客准入。

1. 通过 `POST /api/v1/works` 创建草稿，选择正确的所有者类型和项目 ID（个人作品为 null）。读取 `GET /api/v1/works/{w}` 和 `GET /api/v1/works/{w}/authority`。用当前作品版本和 ETag 通过 `PUT /api/v1/works/{w}/content` 更新正文。这里只保存当前内容，不是历史版本库。
2. 通过 `POST /api/v1/works/{w}/files` 上传原始 `application/octet-stream`，携必需的 `fileName`、`size`、`confirmed=true` 查询参数和原幂等键。上传成功后文件起初未使用，不是公开文件。通过 `GET /api/v1/works/{w}/files?view=MANAGEMENT` 查库存，经 `POST /api/v1/works/{w}/file-uses` 设置下载或封面用途，按规则在正文引用内嵌图片。不要把私有清单地址当作公开文件分享。
3. 设置适用的可见性，再通过 `PUT /api/v1/works/{w}/lifecycle` 执行 `PUBLISH`。读取状态，并以有相应权限的读者核对可见内容及文件访问。署名请求另用 `POST /api/v1/works/{w}/attribution-requests`；待同意不是已接受署名。
4. 取消发布或归档使用对应生命周期动作。永久删除有独立请求和状态；隐藏内容不等于擦除文件数据。

使用各接口要求的作品版本或文件版本以及适用确认、CSRF。冲突后重读；写入响应丢失时，携原键查 `GET /api/v1/me/work-operations/by-key`，不要直接重新上传或发布。

## 相关契约

- [作品管理](../../../specs/zh-CN/collaboration/work-management.md)
