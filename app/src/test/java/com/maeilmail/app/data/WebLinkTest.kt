package com.maeilmail.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 메일 버튼 주소의 ?q= 값 → 질문 ID (웹 questions/index.html과 같은 규칙) */
class WebLinkTest {
    @Test
    fun `질문 ID는 소문자로 맞춘다`() {
        assertEquals("be-100", WebLink.normalizeId("be-100"))
        assertEquals("fe-1", WebLink.normalizeId("FE-1"))
    }

    @Test
    fun `접두어 없는 옛 링크는 프론트엔드 질문`() {
        assertEquals("fe-12", WebLink.normalizeId("12"))
    }

    @Test
    fun `메일 버튼 주소에서 질문 ID를 꺼낸다`() {
        assertEquals("be-100", WebLink.questionId("maeil-mail-reborn.pages.dev", "/questions/", "BE-100"))
        assertEquals("fe-3", WebLink.questionId("Maeil-Mail-Reborn.pages.dev", "/questions", "3"))
    }

    @Test
    fun `11월 23일까지 받은 메일의 옛 주소에서도 질문 ID를 꺼낸다`() {
        assertEquals("be-100", WebLink.questionId("yeonggyu1110.github.io", "/maeil-mail-reborn/questions/", "be-100"))
        assertEquals("fe-1", WebLink.questionId("yeonggyu1110.github.io", "/maeil-mail-reborn/questions/index.html", "1"))
        // 옛 주소의 다른 페이지, 개인 사이트의 다른 경로는 질문이 아니다
        assertNull(WebLink.questionId("yeonggyu1110.github.io", "/maeil-mail-reborn/", "be-100"))
        assertNull(WebLink.questionId("yeonggyu1110.github.io", "/questions/", "be-100"))
    }

    @Test
    fun `다른 호스트나 질문 화면이 아닌 주소에는 열 질문이 없다`() {
        assertNull(WebLink.questionId("example.github.io", "/maeil-mail-reborn/questions/", "be-100"))
        // 미리보기 배포 주소는 받지 않는다
        assertNull(WebLink.questionId("feat-x.maeil-mail-reborn.pages.dev", "/questions/", "be-100"))
        assertNull(WebLink.questionId("maeil-mail-reborn.pages.dev", "/", "be-100"))
        assertNull(WebLink.questionId(null, null, null))
    }

    @Test
    fun `본문 화면을 기준으로 풀린 상대 링크를 웹 질문 화면 기준으로 옮긴다`() {
        // 추가 학습 자료의 [다른 질문](?q=fe-5)은 본문 화면 주소의 q만 바꾼 것으로 풀린다
        assertEquals("/questions/", WebLink.webPath("/android_asset/viewer/viewer.html"))
        assertEquals("/questions/", WebLink.webPath("/android_asset/viewer/"))
        assertEquals("/questions/index.html", WebLink.webPath("/android_asset/viewer/index.html"))
        // ../ 로 올라간 링크는 웹의 맨 앞을 기준으로 한다
        assertEquals("/questions/", WebLink.webPath("/android_asset/questions/"))
        assertEquals("/frontend/toc.md", WebLink.webPath("/android_asset/frontend/toc.md"))
        // /로 시작하는 링크
        assertEquals("/questions/", WebLink.webPath("/questions/"))
        assertEquals("/", WebLink.webPath(null))
    }

    @Test
    fun `옮긴 상대 링크에서 열 질문을 꺼낸다`() {
        assertEquals("fe-5", WebLink.questionId(WebLink.HOST, WebLink.webPath("/android_asset/viewer/viewer.html"), "fe-5"))
        assertEquals("be-12", WebLink.questionId(WebLink.HOST, WebLink.webPath("/android_asset/questions/"), "BE-12"))
        // 질문 화면이 아닌 곳의 q는 질문이 아니다
        assertNull(WebLink.questionId(WebLink.HOST, WebLink.webPath("/android_asset/index.html"), "fe-5"))
    }

    @Test
    fun `알 수 없는 값이면 열지 않는다`() {
        assertNull(WebLink.normalizeId(null))
        assertNull(WebLink.normalizeId(""))
        assertNull(WebLink.normalizeId("xx-1"))
    }
}
