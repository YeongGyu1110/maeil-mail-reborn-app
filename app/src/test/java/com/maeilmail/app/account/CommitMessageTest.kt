package com.maeilmail.app.account

import org.junit.Assert.assertEquals
import org.junit.Test

/** 메모 커밋 메시지: 커밋 창에서 정한 첫 줄과 설명 (웹 commitMessageText, defaultCommitSummary와 같다) */
class CommitMessageTest {
    private val fallback = GitHubApi.defaultCommitSummary("be-148", "제목", exists = true)

    @Test
    fun `기본 첫 줄은 파일이 있으면 수정, 없으면 추가`() {
        assertEquals("메모 수정: BE-148 제목", GitHubApi.defaultCommitSummary("be-148", "제목", exists = true))
        assertEquals("메모 추가: FE-1 제목", GitHubApi.defaultCommitSummary("fe-1", "제목", exists = false))
        assertEquals("메모 추가: FE-1", GitHubApi.defaultCommitSummary("fe-1", "", exists = false))
    }

    @Test
    fun `커밋 창 없이 저장하면 기본 첫 줄`() {
        assertEquals(fallback, GitHubApi.commitMessageText(null, fallback))
    }

    @Test
    fun `첫 줄을 비워 두면 기본 첫 줄을 쓴다`() {
        assertEquals(fallback, GitHubApi.commitMessageText(GitHubApi.CommitMessage("", ""), fallback))
        assertEquals(fallback, GitHubApi.commitMessageText(GitHubApi.CommitMessage("   ", ""), fallback))
    }

    @Test
    fun `설명이 있으면 첫 줄과 빈 줄로 나눈다`() {
        assertEquals(
            "메모 수정: 예외 정리\n\n체크 예외와 언체크 예외를 나눴다",
            GitHubApi.commitMessageText(GitHubApi.CommitMessage(" 메모 수정: 예외 정리 ", "체크 예외와 언체크 예외를 나눴다\n"), fallback),
        )
        assertEquals("$fallback\n\n설명만 썼다", GitHubApi.commitMessageText(GitHubApi.CommitMessage("", "설명만 썼다"), fallback))
    }
}
