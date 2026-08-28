package message

import "errors"

var (
	ErrChannelNotFound   = errors.New("channel not found")
	ErrMessageNotFound   = errors.New("message not found in this channel")
	ErrNotOriginalAuthor = errors.New("only the original author can edit this message")
)
