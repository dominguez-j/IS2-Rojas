package channel

import "time"

type Channel struct {
	ID        uint      `gorm:"primaryKey"`
	Name      string    `gorm:"column:name;unique;not null;size:50"`
	CreatedAt time.Time `gorm:"autoCreateTime"`
}

type CreateChannelRequest struct {
	Name string `json:"name" binding:"required,min=1,max=50"`
}

type ChannelResponse struct {
	ID        uint      `json:"id"`
	Name      string    `json:"name"`
	CreatedAt time.Time `json:"createdAt"`
}

type ApiResponse struct {
	Data any `json:"data"`
}
