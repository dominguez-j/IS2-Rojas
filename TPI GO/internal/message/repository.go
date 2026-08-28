package message

import "gorm.io/gorm"

type Repository interface {
	ChannelExists(channelID uint) (bool, error)
	FindByChannelId(channelID uint) ([]Message, error)
	FindByIdAndChannelId(id, channelID uint) (*Message, error)
	Save(message *Message) error
}

type repository struct {
	db *gorm.DB
}

func NewRepository(db *gorm.DB) Repository {
	return &repository{db: db}
}

func (r *repository) ChannelExists(channelID uint) (bool, error) {
	var count int64
	err := r.db.Table("channels").Where("id = ?", channelID).Count(&count).Error
	return count > 0, err
}

func (r *repository) FindByChannelId(channelID uint) ([]Message, error) {
	var messages []Message
	err := r.db.Where("channel_id = ?", channelID).Order("created_at asc, id asc").Find(&messages).Error
	return messages, err
}

func (r *repository) FindByIdAndChannelId(id, channelID uint) (*Message, error) {
	var message Message
	err := r.db.Where("id = ? AND channel_id = ?", id, channelID).First(&message).Error
	return &message, err
}

func (r *repository) Save(message *Message) error {
	return r.db.Save(message).Error
}
