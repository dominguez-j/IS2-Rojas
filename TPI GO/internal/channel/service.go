package channel

type Service interface {
	CreateChannel(req CreateChannelRequest) (ChannelResponse, error)
	GetAllChannels() ([]ChannelResponse, error)
}

type service struct {
	repo Repository
}

func NewService(repo Repository) Service {
	return &service{repo: repo}
}

func (s *service) CreateChannel(req CreateChannelRequest) (ChannelResponse, error) {
	exists, err := s.repo.ExistsByName(req.Name)
	if err != nil {
		return ChannelResponse{}, err
	}
	if exists {
		return ChannelResponse{}, ErrDuplicateChannel
	}

	channel := Channel{Name: req.Name}
	if err := s.repo.Create(&channel); err != nil {
		return ChannelResponse{}, err
	}

	return mapToResponse(channel), nil
}

func (s *service) GetAllChannels() ([]ChannelResponse, error) {
	channels, err := s.repo.FindAll()
	if err != nil {
		return nil, err
	}

	var responses []ChannelResponse
	for _, ch := range channels {
		responses = append(responses, mapToResponse(ch))
	}
	return responses, nil
}

func mapToResponse(ch Channel) ChannelResponse {
	return ChannelResponse(ch)
}
