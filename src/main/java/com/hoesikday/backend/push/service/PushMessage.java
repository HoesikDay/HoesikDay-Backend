package com.hoesikday.backend.push.service;

/** 알림 내용. url은 누르면 열 화면(예: /meetings/12), 같은 tag의 알림은 쌓이지 않고 새 알림으로 교체 */
public record PushMessage(String title, String body, String url, String tag) {
}
