package com.deepsight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 管理员上传新增或更新 Markdown 知识库文档入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UploadDocumentRequest {

    /** 文档唯一编码（字母、数字、连字符或下划线） */
    @NotBlank(message = "文档编码不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_-]{3,64}$", message = "文档编码需为 3~64 位字母、数字、连字符或下划线")
    private String docCode;

    /** 文档标题 */
    @NotBlank(message = "文档标题不能为空")
    @Size(max = 200, message = "文档标题不能超过 200 字")
    private String title;

    /** 文档分类 */
    @NotBlank(message = "文档分类不能为空")
    @Size(max = 64, message = "文档分类不能超过 64 字")
    private String category;

    /** Markdown 正文（限制最大 50KB 防止恶意超大文档刷爆嵌入额度） */
    @NotBlank(message = "Markdown 正文不能为空")
    @Size(max = 50000, message = "单篇文档长度不能超过 50000 字符")
    private String contentMd;
}
