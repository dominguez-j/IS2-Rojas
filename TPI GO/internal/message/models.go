package message

import "time"

type Message struct {
	ID        uint      `gorm:"primaryKey"`
	ChannelID uint      `gorm:"not null"`
	AuthorID  uint      `gorm:"not null"`
	Content   string    `gorm:"type:text;not null"`
	CreatedAt time.Time `gorm:"autoCreateTime"`
	EditedAt  *time.Time
}

type SendOrEditMessageEvent struct {
	ID       *uint  `json:"id"`
	AuthorID uint   `json:"authorId" binding:"required"`
	Content  string `json:"content" binding:"required,max=2000"`
}

type MessageResponse struct {
	ID        uint       `json:"id"`
	ChannelID uint       `json:"channelId"`
	AuthorID  uint       `json:"authorId"`
	Content   string     `json:"content"`
	CreatedAt time.Time  `json:"createdAt"`
	EditedAt  *time.Time `json:"editedAt"`
}
