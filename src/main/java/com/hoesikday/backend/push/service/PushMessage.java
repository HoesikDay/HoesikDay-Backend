package com.hoesikday.backend.push.service;

/**
 * 알림 하나의 내용. JSON으로 바꿔 암호화해 보내고, 프론트 서비스 워커가 풀어서 보여 준다.
 *
 * @param title 알림 제목
 * @param body  알림 내용
 * @param url   누르면 열 화면 (예: /meetings/12)
 * @param tag   같은 tag의 알림은 새 알림이 이전 알림을 바꾼다 (같은 회식 알림이 쌓이지 않게)
 */
public record PushMessage(String title, String body, String url, String tag) {
}
