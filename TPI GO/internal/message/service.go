package message

import (
	"strings"
	"time"
)

type Service interface {
	GetMessagesByChannelId(channelID uint) ([]MessageResponse, error)
	HandleSendOrEditMessage(channelID uint, event SendOrEditMessageEvent) (MessageResponse, error)
}

type service struct {
	repo Repository
}

func NewService(repo Repository) Service {
	return &service{repo: repo}
}

func (s *service) GetMessagesByChannelId(channelID uint) ([]MessageResponse, error) {
	exists, err := s.repo.ChannelExists(channelID)
	if err != nil || !exists {
		return nil, ErrChannelNotFound
	}

	messages, err := s.repo.FindByChannelId(channelID)
	if err != nil {
		return nil, err
	}

	var responses []MessageResponse
	for _, m := range messages {
		responses = append(responses, mapToResponse(m))
	}
	return responses, nil
}

func (s *service) HandleSendOrEditMessage(channelID uint, event SendOrEditMessageEvent) (MessageResponse, error) {
	if event.ID == nil {
		return s.createMessage(channelID, event)
	}
	return s.editMessage(channelID, event)
}

func (s *service) createMessage(channelID uint, event SendOrEditMessageEvent) (MessageResponse, error) {
	exists, err := s.repo.ChannelExists(channelID)
	if err != nil || !exists {
		return MessageResponse{}, ErrChannelNotFound
	}

	msg := Message{
		ChannelID: channelID,
		AuthorID:  event.AuthorID,
		Content:   strings.TrimSpace(event.Content),
	}

	if err := s.repo.Save(&msg); err != nil {
		return MessageResponse{}, err
	}
	return mapToResponse(msg), nil
}

func (s *service) editMessage(channelID uint, event SendOrEditMessageEvent) (MessageResponse, error) {
	msg, err := s.repo.FindByIdAndChannelId(*event.ID, channelID)
	if err != nil {
		return MessageResponse{}, ErrMessageNotFound
	}

	if msg.AuthorID != event.AuthorID {
		return MessageResponse{}, ErrNotOriginalAuthor
	}

	now := time.Now()
	msg.Content = strings.TrimSpace(event.Content)
	msg.EditedAt = &now

	if err := s.repo.Save(msg); err != nil {
		return MessageResponse{}, err
	}
	return mapToResponse(*msg), nil
}

func mapToResponse(m Message) MessageResponse {
	return MessageResponse(m)
}
