package com.formotouch.app.model

import org.json.JSONArray
import org.json.JSONObject

data class KioskButtonPrior(
    val id: String,
    val label: String,
    val boundingBox: NormalizedRect,
    val isHighRisk: Boolean = false,
    val nextPageId: String? = null,
    val iconAlias: String? = null
) {
    fun toPanelTarget(): PanelButtonTarget = PanelButtonTarget(
        id = id,
        label = iconAlias?.takeIf { it.isNotBlank() } ?: label,
        boundingBox = boundingBox,
        isHighRisk = isHighRisk || HighRiskKeywordMatcher.isHighRiskLabel(label)
    )
}

data class KioskPagePrior(
    val pageId: String,
    val stepIndex: Int,
    val titleAnchor: String,
    val promptZh: String,
    val buttons: List<KioskButtonPrior>
)

data class KioskProfile(
    val id: String,
    val name: String,
    val category: String,
    val screenWidthMm: Int = 340,
    val screenHeightMm: Int = 520,
    val cornerTagIds: List<Int> = listOf(0, 1, 2, 3),
    val pages: List<KioskPagePrior>
) {
    fun page(pageId: String): KioskPagePrior? = pages.firstOrNull { it.pageId == pageId }
    val firstPage: KioskPagePrior get() = pages.first()
}

object KioskPriorRegistry {
    const val URI_PREFIX = "formotouch://kiosk/"

    private fun rect(col: Int, row: Int): NormalizedRect {
        val left = if (col == 0) 0.06f else 0.52f
        val top = when (row) {
            0 -> 0.22f
            1 -> 0.47f
            else -> 0.72f
        }
        return NormalizedRect(left, top, left + 0.42f, top + 0.21f)
    }

    val clinicCheckin = KioskProfile(
        id = "clinic-checkin-v1",
        name = "醫院非交易報到取號機",
        category = "醫療報到",
        pages = listOf(
            KioskPagePrior(
                pageId = "dept",
                stepIndex = 1,
                titleAnchor = "步驟一請選科別",
                promptZh = "步驟 1／3：請選擇報到科別",
                buttons = listOf(
                    KioskButtonPrior("c1_internal", "內科", rect(0, 0), nextPageId = "confirm"),
                    KioskButtonPrior("c1_ophth", "眼科", rect(1, 0), nextPageId = "confirm"),
                    KioskButtonPrior("c1_rehab", "復健科", rect(0, 1), nextPageId = "confirm"),
                    KioskButtonPrior("c1_dent", "牙科", rect(1, 1), nextPageId = "confirm"),
                    KioskButtonPrior("c1_help", "叫號查詢", rect(0, 2), nextPageId = "confirm"),
                    KioskButtonPrior("c1_cancel", "取消", rect(1, 2), isHighRisk = true)
                )
            ),
            KioskPagePrior(
                pageId = "confirm",
                stepIndex = 2,
                titleAnchor = "步驟二核對報到",
                promptZh = "步驟 2／3：請選擇報到項目",
                buttons = listOf(
                    KioskButtonPrior("c2_morning", "上午診報到", rect(0, 0), nextPageId = "ticket"),
                    KioskButtonPrior("c2_afternoon", "下午診報到", rect(1, 0), nextPageId = "ticket"),
                    KioskButtonPrior("c2_priority", "無障礙優先", rect(0, 1), nextPageId = "ticket"),
                    KioskButtonPrior("c2_back", "回上一頁", rect(1, 1), nextPageId = "dept"),
                    KioskButtonPrior("c2_voice", "語音說明", rect(0, 2), nextPageId = "ticket"),
                    KioskButtonPrior("c2_cancel", "取消", rect(1, 2), isHighRisk = true)
                )
            ),
            KioskPagePrior(
                pageId = "ticket",
                stepIndex = 3,
                titleAnchor = "步驟三領取號碼",
                promptZh = "步驟 3／3：請點選領取號碼牌完成報到",
                buttons = listOf(
                    KioskButtonPrior("c3_print", "領取號碼牌", rect(0, 0), nextPageId = "done"),
                    KioskButtonPrior("c3_sms", "簡訊提醒", rect(1, 0), nextPageId = "done"),
                    KioskButtonPrior("c3_back", "回上一頁", rect(0, 1), nextPageId = "confirm"),
                    KioskButtonPrior("c3_done", "完成離開", rect(1, 1), nextPageId = "dept"),
                    KioskButtonPrior("c3_assist", "呼叫志工", rect(0, 2), nextPageId = "done"),
                    KioskButtonPrior("c3_cancel", "取消", rect(1, 2), isHighRisk = true)
                )
            )
        )
    )

    val diningOrder = KioskProfile(
        id = "kiosk-order-v1",
        name = "連鎖餐飲點餐機",
        category = "餐飲點餐",
        pages = listOf(
            KioskPagePrior(
                pageId = "main",
                stepIndex = 1,
                titleAnchor = "步驟一選擇主餐",
                promptZh = "步驟 1／3：請選擇主餐",
                buttons = listOf(
                    KioskButtonPrior("o1_chicken", "脆雞套餐", rect(0, 0), nextPageId = "drink"),
                    KioskButtonPrior("o1_beef", "牛肉堡", rect(1, 0), nextPageId = "drink"),
                    KioskButtonPrior("o1_fish", "鱈魚堡", rect(0, 1), nextPageId = "drink"),
                    KioskButtonPrior("o1_salad", "鮮蔬沙拉", rect(1, 1), nextPageId = "drink"),
                    KioskButtonPrior("o1_rice", "照燒飯", rect(0, 2), nextPageId = "drink"),
                    KioskButtonPrior("o1_cancel", "取消", rect(1, 2), isHighRisk = true)
                )
            ),
            KioskPagePrior(
                pageId = "drink",
                stepIndex = 2,
                titleAnchor = "步驟二選擇飲品",
                promptZh = "步驟 2／3：請選擇飲品",
                buttons = listOf(
                    KioskButtonPrior("o2_tea", "無糖紅茶", rect(0, 0), nextPageId = "pickup"),
                    KioskButtonPrior("o2_green", "綠茶", rect(1, 0), nextPageId = "pickup"),
                    KioskButtonPrior("o2_soup", "玉米濃湯", rect(0, 1), nextPageId = "pickup"),
                    KioskButtonPrior("o2_water", "礦泉水", rect(1, 1), nextPageId = "pickup"),
                    KioskButtonPrior("o2_back", "回上一頁", rect(0, 2), nextPageId = "main"),
                    KioskButtonPrior("o2_cancel", "取消", rect(1, 2), isHighRisk = true)
                )
            ),
            KioskPagePrior(
                pageId = "pickup",
                stepIndex = 3,
                titleAnchor = "步驟三取餐方式",
                promptZh = "步驟 3／3：請選擇內用或外帶（非交易取號）",
                buttons = listOf(
                    KioskButtonPrior("o3_dine", "內用取號", rect(0, 0), nextPageId = "done"),
                    KioskButtonPrior("o3_takeout", "外帶取號", rect(1, 0), nextPageId = "done"),
                    KioskButtonPrior("o3_bag", "加購提袋", rect(0, 1), nextPageId = "done"),
                    KioskButtonPrior("o3_back", "回上一頁", rect(1, 1), nextPageId = "drink"),
                    KioskButtonPrior("o3_staff", "櫃檯協助", rect(0, 2), nextPageId = "done"),
                    KioskButtonPrior("o3_pay", "線上付款", rect(1, 2), isHighRisk = true)
                )
            )
        )
    )

    val builtins: List<KioskProfile> = listOf(clinicCheckin, diningOrder)

    fun findById(id: String, custom: List<KioskProfile> = emptyList()): KioskProfile? =
        (custom + builtins).firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }

    fun parseNfcUri(payload: String): String? {
        val trimmed = payload.trim()
        if (trimmed.startsWith(URI_PREFIX, ignoreCase = true)) {
            return trimmed.substring(URI_PREFIX.length).trim('/').takeIf { it.isNotBlank() }
        }
        if (trimmed.startsWith("kiosk:", ignoreCase = true)) {
            return trimmed.substring(6).trim().takeIf { it.isNotBlank() }
        }
        return null
    }

    fun toJson(profile: KioskProfile): String {
        val root = JSONObject()
        root.put("id", profile.id)
        root.put("name", profile.name)
        root.put("category", profile.category)
        root.put("screenWidthMm", profile.screenWidthMm)
        root.put("screenHeightMm", profile.screenHeightMm)
        val tags = JSONArray()
        profile.cornerTagIds.forEach { tags.put(it) }
        root.put("cornerTagIds", tags)
        val pagesArr = JSONArray()
        for (page in profile.pages) {
            val po = JSONObject()
            po.put("pageId", page.pageId)
            po.put("stepIndex", page.stepIndex)
            po.put("titleAnchor", page.titleAnchor)
            po.put("promptZh", page.promptZh)
            val btns = JSONArray()
            for (b in page.buttons) {
                val bo = JSONObject()
                bo.put("id", b.id)
                bo.put("label", b.label)
                bo.put("left", b.boundingBox.left.toDouble())
                bo.put("top", b.boundingBox.top.toDouble())
                bo.put("right", b.boundingBox.right.toDouble())
                bo.put("bottom", b.boundingBox.bottom.toDouble())
                bo.put("isHighRisk", b.isHighRisk)
                if (b.nextPageId != null) bo.put("nextPageId", b.nextPageId)
                if (b.iconAlias != null) bo.put("iconAlias", b.iconAlias)
                btns.put(bo)
            }
            po.put("buttons", btns)
            pagesArr.put(po)
        }
        root.put("pages", pagesArr)
        return root.toString(2)
    }

    fun fromJson(raw: String): KioskProfile {
        val root = JSONObject(raw)
        val tagsArr = root.optJSONArray("cornerTagIds")
        val tags = if (tagsArr != null && tagsArr.length() == 4) {
            List(4) { tagsArr.getInt(it) }
        } else listOf(0, 1, 2, 3)
        val pagesArr = root.getJSONArray("pages")
        val pages = List(pagesArr.length()) { i ->
            val po = pagesArr.getJSONObject(i)
            val btnsArr = po.getJSONArray("buttons")
            val buttons = List(btnsArr.length()) { j ->
                val bo = btnsArr.getJSONObject(j)
                KioskButtonPrior(
                    id = bo.getString("id"),
                    label = bo.getString("label"),
                    boundingBox = NormalizedRect(
                        left = bo.getDouble("left").toFloat(),
                        top = bo.getDouble("top").toFloat(),
                        right = bo.getDouble("right").toFloat(),
                        bottom = bo.getDouble("bottom").toFloat()
                    ),
                    isHighRisk = bo.optBoolean("isHighRisk", false),
                    nextPageId = bo.optString("nextPageId").takeIf { it.isNotBlank() },
                    iconAlias = bo.optString("iconAlias").takeIf { it.isNotBlank() }
                )
            }
            KioskPagePrior(
                pageId = po.getString("pageId"),
                stepIndex = po.optInt("stepIndex", i + 1),
                titleAnchor = po.optString("titleAnchor", ""),
                promptZh = po.optString("promptZh", ""),
                buttons = buttons
            )
        }
        require(pages.isNotEmpty()) { "Kiosk profile must contain at least one page" }
        return KioskProfile(
            id = root.getString("id"),
            name = root.getString("name"),
            category = root.optString("category", "自訂機台"),
            screenWidthMm = root.optInt("screenWidthMm", 340),
            screenHeightMm = root.optInt("screenHeightMm", 520),
            cornerTagIds = tags,
            pages = pages
        )
    }
}
